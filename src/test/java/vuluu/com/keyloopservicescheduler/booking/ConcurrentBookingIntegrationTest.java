package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static vuluu.com.keyloopservicescheduler.support.TestData.nextMondayAt;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import vuluu.com.keyloopservicescheduler.domain.AppointmentRepository;
import vuluu.com.keyloopservicescheduler.domain.CustomerRepository;
import vuluu.com.keyloopservicescheduler.domain.DealershipRepository;
import vuluu.com.keyloopservicescheduler.domain.ServiceBayRepository;
import vuluu.com.keyloopservicescheduler.domain.ServiceTypeRepository;
import vuluu.com.keyloopservicescheduler.domain.TechnicianRepository;
import vuluu.com.keyloopservicescheduler.domain.VehicleRepository;
import vuluu.com.keyloopservicescheduler.observability.BookingMetrics;
import vuluu.com.keyloopservicescheduler.support.AbstractIntegrationTest;
import vuluu.com.keyloopservicescheduler.support.TestData.Workshop;

/**
 * REQ-2.8: no technician or bay is ever in two overlapping CONFIRMED appointments, even when
 * requests race. Two tests, as agreed for OQ-6:
 * <ol>
 *   <li>a natural race, which proves the invariant but cannot predict which refusal reason each
 *       loser sees (that depends on thread timing);</li>
 *   <li>forced races, which deterministically reproduce "pre-check saw it free, then someone else
 *       took it before our insert" and assert the exact outcome.</li>
 * </ol>
 */
class ConcurrentBookingIntegrationTest extends AbstractIntegrationTest {

  private static final int THREADS = 20;

  @Autowired DealershipRepository dealerships;
  @Autowired ServiceTypeRepository serviceTypes;
  @Autowired VehicleRepository vehicles;
  @Autowired CustomerRepository customers;
  @Autowired TechnicianRepository technicians;
  @Autowired ServiceBayRepository bays;
  @Autowired AppointmentRepository appointments;
  @Autowired BookingRules rules;
  @Autowired AvailabilityChecker availabilityChecker;
  @Autowired CandidateOrdering ordering;
  @Autowired BookingMetrics metrics;
  @Autowired MeterRegistry meterRegistry;
  @Autowired PlatformTransactionManager transactionManager;

  /** A workshop with exactly one qualified technician and one compatible bay for an oil change. */
  private Workshop singleSlotWorkshop() {
    Workshop w = data.workshop();
    jdbc.update("DELETE FROM technician_skill WHERE technician_id = ?", w.evTech());
    return w;
  }

  private BookingService serviceWithListener(BookingAttemptListener listener) {
    return new BookingService(dealerships, serviceTypes, vehicles, customers, technicians, bays, appointments,
        rules, availabilityChecker, ordering, metrics, listener, transactionManager);
  }

  /**
   * Simulated latency between the pre-check and the insert. Without it the threads finish their
   * check-then-insert almost one after another, and mutation testing showed this test still passed
   * with the exclusion constraints REMOVED, i.e. it was not exercising the race at all. With a
   * realistic delay many threads pass the pre-check together and only the database can stop them.
   */
  private static final long PRE_INSERT_DELAY_MS = 100;

  @Test
  @DisplayName("REQ-2.8 natural race: 20 concurrent requests for the last slot -> exactly 1 confirmed, 19 x 409")
  void naturalRace() throws Exception {
    Workshop w = singleSlotWorkshop();
    BookingService racingService = serviceWithListener((attempt, technicianId, bayId) -> {
      try {
        Thread.sleep(PRE_INSERT_DELAY_MS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    });
    OffsetDateTime start = nextMondayAt(9, 0);
    List<Long> vehicleIds = new ArrayList<>();
    for (int i = 0; i < THREADS; i++) {
      vehicleIds.add(data.vehicle()); // distinct vehicles: only technician and bay are contended
    }

    CountDownLatch gate = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(THREADS);
    List<Future<Object>> futures = new ArrayList<>();
    for (long vehicleId : vehicleIds) {
      Callable<Object> task = () -> {
        gate.await();
        try {
          return racingService.book(new BookingCommand(w.dealershipId(), vehicleId, w.oilChange(), start));
        } catch (BookingException e) {
          return e;
        }
      };
      futures.add(pool.submit(task));
    }
    gate.countDown();
    pool.shutdown();
    assertThat(pool.awaitTermination(60, TimeUnit.SECONDS)).isTrue();

    List<AppointmentDetails> confirmed = new ArrayList<>();
    List<BookingException> refused = new ArrayList<>();
    for (Future<Object> f : futures) {
      Object result = f.get();
      if (result instanceof AppointmentDetails a) {
        confirmed.add(a);
      } else {
        refused.add((BookingException) result);
      }
    }

    assertThat(confirmed).hasSize(1);
    assertThat(refused).hasSize(THREADS - 1);
    assertThat(refused).allSatisfy(e -> {
      assertThat(e.code()).isEqualTo(ErrorCode.NOT_BOOKABLE);
      // Which reason a loser sees depends on timing: before or after the winner committed.
      assertThat(e.reasons()).isNotEmpty().isSubsetOf(
          ReasonCode.NO_QUALIFIED_TECHNICIAN_AVAILABLE, ReasonCode.NO_BAY_AVAILABLE,
          ReasonCode.SLOT_TAKEN_CONCURRENTLY);
    });
    // The real invariant, checked in the database itself.
    Integer overlapping = jdbc.queryForObject("""
        SELECT count(*) FROM appointment
        WHERE status = 'CONFIRMED' AND technician_id = ?
          AND tstzrange(start_at, end_at, '[)') && tstzrange(?, ?, '[)')""",
        Integer.class, w.generalTech(), start, start.plusMinutes(60));
    assertThat(overlapping).isEqualTo(1);
    assertThat(countConfirmedAppointments()).isEqualTo(1);
    // Evidence that the race really happened: some losers passed the pre-check and were stopped
    // by the database (SLOT_TAKEN_CONCURRENTLY), not by the pre-check.
    assertThat(refused).anySatisfy(e -> assertThat(e.reasons()).contains(ReasonCode.SLOT_TAKEN_CONCURRENTLY));
  }

  @Test
  @DisplayName("OQ-6 forced race: pre-check passes, a concurrent booking takes the only slot -> 409 SLOT_TAKEN_CONCURRENTLY")
  void forcedRaceWithNoAlternative() {
    Workshop w = singleSlotWorkshop();
    OffsetDateTime start = nextMondayAt(9, 0);
    long rival = data.vehicle();
    long mine = data.vehicle();
    double retriesBefore = retryCount("TECHNICIAN") + retryCount("BAY");

    AtomicBoolean raced = new AtomicBoolean();
    BookingService service = serviceWithListener((attempt, technicianId, bayId) -> {
      if (raced.compareAndSet(false, true)) {
        // Committed by "another request" between our pre-check and our insert.
        data.appointment(w.dealershipId(), rival, w.oilChange(), technicianId, bayId, start, start.plusMinutes(60));
      }
    });

    assertThatThrownBy(() -> service.book(new BookingCommand(w.dealershipId(), mine, w.oilChange(), start)))
        .isInstanceOfSatisfying(BookingException.class, e -> {
          assertThat(e.code()).isEqualTo(ErrorCode.NOT_BOOKABLE);
          assertThat(e.reasons()).containsExactly(ReasonCode.SLOT_TAKEN_CONCURRENTLY);
        });
    assertThat(retryCount("TECHNICIAN") + retryCount("BAY")).isEqualTo(retriesBefore + 1);
    assertThat(countConfirmedAppointments()).isEqualTo(1); // only the rival's
  }

  @Test
  @DisplayName("OQ-8 forced race: only the clashing resource is replaced, and the retry succeeds")
  void forcedRaceRetriesWithNextTechnician() {
    Workshop w = data.workshop(); // two technicians qualified for an oil change
    long bay2 = data.bay(w.dealershipId(), "Bay 2", "GENERAL");
    OffsetDateTime start = nextMondayAt(9, 0);
    long rival = data.vehicle();
    long mine = data.vehicle();

    AtomicBoolean raced = new AtomicBoolean();
    BookingService service = serviceWithListener((attempt, technicianId, bayId) -> {
      if (raced.compareAndSet(false, true)) {
        // The rival takes our first technician, but in a different bay.
        data.appointment(w.dealershipId(), rival, w.oilChange(), technicianId, bay2, start, start.plusMinutes(60));
      }
    });

    AppointmentDetails booked = service.book(new BookingCommand(w.dealershipId(), mine, w.oilChange(), start));

    assertThat(booked.technician().id()).isEqualTo(w.evTech());     // technician replaced
    assertThat(booked.serviceBay().id()).isEqualTo(w.generalBay()); // bay kept
    assertThat(countConfirmedAppointments()).isEqualTo(2);
  }

  @Test
  @DisplayName("OQ-20 forced race: the same vehicle booked concurrently -> VEHICLE_ALREADY_BOOKED, not retried")
  void forcedRaceOnVehicle() {
    Workshop w = data.workshop();
    long bay2 = data.bay(w.dealershipId(), "Bay 2", "GENERAL");
    OffsetDateTime start = nextMondayAt(9, 0);
    long vehicle = data.vehicle();

    AtomicBoolean raced = new AtomicBoolean();
    long[] rivalId = new long[1];
    BookingService service = serviceWithListener((attempt, technicianId, bayId) -> {
      if (raced.compareAndSet(false, true)) {
        long otherTech = technicianId == w.generalTech() ? w.evTech() : w.generalTech();
        rivalId[0] = data.appointment(w.dealershipId(), vehicle, w.oilChange(), otherTech, bay2,
            start, start.plusMinutes(60));
      }
    });

    assertThatThrownBy(() -> service.book(new BookingCommand(w.dealershipId(), vehicle, w.oilChange(), start)))
        .isInstanceOfSatisfying(BookingException.class, e -> {
          assertThat(e.reasons()).containsExactly(ReasonCode.VEHICLE_ALREADY_BOOKED);
          assertThat(e.conflictingAppointmentId()).isEqualTo(rivalId[0]);
        });
  }

  private double retryCount(String resource) {
    var counter = meterRegistry.find("booking.retry").tag("resource", resource).counter();
    return counter == null ? 0 : counter.count();
  }
}
