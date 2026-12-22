package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import vuluu.com.keyloopservicescheduler.booking.service.ResourceClash;
import vuluu.com.keyloopservicescheduler.booking.support.AbstractApiIT;
import vuluu.com.keyloopservicescheduler.booking.support.RecordingAttemptListener.Attempt;
import vuluu.com.keyloopservicescheduler.booking.support.RecordingAttemptListener.Clash;

/**
 * Phase 3 concurrency (issue #6) on a real PostgreSQL 16: the exclusion constraints are the final guard (REQ-2.8)
 * and BookingService maps a lost race to a retry or a 409 (OQ-6, OQ-8, OQ-17, OQ-20). The race window is controlled
 * through the {@code BookingAttemptListener} test seam (P-3, P-4); steps F1.8a-F1.8e in flows/f1-create-booking.md.
 */
class BookingConcurrencyIT extends AbstractApiIT {

  static final String START = "2027-01-05T09:00:00Z";
  static final String END = "2027-01-05T10:00:00Z";

  @Test
  @DisplayName("T3.5/REQ-2.8/P-4/D3-3: 8 parallel requests for the last slot -> exactly one 201, one CONFIRMED row, "
      + "the database stopped at least one loser, no deadlock")
  void naturalRace() throws Exception {
    int threads = 8;
    fx.technician("Only technician", fx.generalSkill);
    fx.bay("Only bay", "GENERAL");
    List<Long> vehicles = new ArrayList<>();
    for (int i = 0; i < threads; i++) {
      vehicles.add(fx.vehicle("WVWZZZ1JZXW1000" + (10 + i), fx.owner1));
    }
    // P-4: every request passes the pre-check, then waits, so they all reach the insert together.
    attempts.beforeInsertDo((attempt, technicianId, bayId) -> Thread.sleep(100));

    CountDownLatch ready = new CountDownLatch(threads);
    CountDownLatch go = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
    try {
      for (long vehicle : vehicles) {
        futures.add(pool.submit(() -> {
          ready.countDown();
          go.await();
          return book(vehicle, fx.oil, fx.london, START).andReturn().getResponse();
        }));
      }
      assertThat(ready.await(10, TimeUnit.SECONDS)).as("all threads ready").isTrue();
      long started = System.nanoTime();
      go.countDown();

      List<Integer> statuses = new ArrayList<>();
      for (Future<MockHttpServletResponse> f : futures) {
        MockHttpServletResponse r = f.get(30, TimeUnit.SECONDS);
        statuses.add(r.getStatus());
        if (r.getStatus() == 409) {
          assertThat((String) JsonPath.read(r.getContentAsString(), "$.code"))
              .as("OQ-6 every loser gets NOT_BOOKABLE").isEqualTo("NOT_BOOKABLE");
        }
      }

      assertThat(statuses).as("REQ-2.8 exactly one winner, all others 409: %s", statuses)
          .containsOnly(201, 409).filteredOn(s -> s == 201).hasSize(1);
      assertThat(confirmedOverlapping()).as("REQ-2.8 exactly one CONFIRMED row overlaps the slot").isEqualTo(1);
      System.out.printf("T3.5 natural race: %d requests in %d ms, statuses %s, clashes %s%n", threads,
          TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started), statuses, attempts.clashes());
      assertThat(attempts.clashes()).as("P-4 the race really happened: the database stopped at least one loser")
          .isNotEmpty();
      assertThat(attempts.clashes()).as("D3-3 row locks queue the inserts: the D3-2 deadlock path is not hit")
          .extracting(Clash::clash).doesNotContain(ResourceClash.DEADLOCK);
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  @DisplayName("D3-4/OQ-8/OQ-17: 6 parallel requests, 6 technicians and 6 bays free -> every request gets a 201")
  void enoughResourcesForEveryone() throws Exception {
    // 6, not more: replacements are random, and a bigger burst can, rarely, use up all attempts (OQ-17, D3-4).
    int threads = 6;
    List<Long> vehicles = new ArrayList<>();
    for (int i = 0; i < threads; i++) {
      fx.technician("Tech " + i, fx.generalSkill);
      fx.bay("Bay " + i, "GENERAL");
      vehicles.add(fx.vehicle("WVWZZZ1JZXW2000" + (10 + i), fx.owner1));
    }
    // P-4: all pre-checks see everything free, so all first attempts want the same technician and bay.
    attempts.beforeInsertDo((attempt, technicianId, bayId) -> {
      if (attempt == 1) {
        Thread.sleep(100);
      }
    });

    ExecutorService pool = Executors.newFixedThreadPool(threads);
    try {
      List<Future<Integer>> futures = new ArrayList<>();
      for (long vehicle : vehicles) {
        futures.add(pool.submit(() -> book(vehicle, fx.oil, fx.london, START).andReturn().getResponse().getStatus()));
      }
      List<Integer> statuses = new ArrayList<>();
      for (Future<Integer> f : futures) {
        statuses.add(f.get(30, TimeUnit.SECONDS));
      }

      int mostAttempts = attempts.attempts().stream().mapToInt(Attempt::attempt).max().orElseThrow();
      System.out.printf("D3-4 enough resources: statuses %s, most attempts used %d%n", statuses, mostAttempts);
      assertThat(attempts.clashes()).as("P-4 the race really happened").isNotEmpty();
      assertThat(statuses).as("D3-4 nobody is refused while technicians and bays are free").containsOnly(201);
      assertThat(confirmedOverlapping()).as("every booking is stored").isEqualTo(threads);
    } finally {
      pool.shutdownNow();
    }
  }

  @Nested
  @DisplayName("T3.6 forced races: a competing appointment is committed just before attempt 1 (P-3)")
  class ForcedRace {

    @Test
    @DisplayName("T3.6a/OQ-6/F1.8e: technician taken, no other qualified technician -> 409 SLOT_TAKEN_CONCURRENTLY")
    void noAlternativeTechnician() throws Exception {
      long tech = fx.technician("Only technician", fx.generalSkill);
      fx.bay("Bay 1", "GENERAL");
      long bay2 = fx.bay("Bay 2", "GENERAL");
      // Same technician, other bay and vehicle: only appointment_technician_no_overlap can fire.
      competitorBeforeFirstAttempt(tech, bay2, fx.vehicle2);

      MockHttpServletResponse r = book(fx.vehicle1, fx.oil, fx.london, START).andReturn().getResponse();

      assertThat(r.getStatus()).as("F1.8e 409").isEqualTo(409);
      assertThat((List<String>) JsonPath.read(r.getContentAsString(), "$.reasons"))
          .as("F1.8e reason").containsExactly("SLOT_TAKEN_CONCURRENTLY");
      assertThat(attempts.clashes()).as("F1.8a technician clash on attempt 1")
          .containsExactly(new Clash(1, ResourceClash.TECHNICIAN));
      assertThat(attempts.attempts()).as("F1.8c re-query found nobody: no second attempt").hasSize(1);
      assertThat(confirmedOverlapping()).as("only the competitor is stored").isEqualTo(1);
    }

    @Test
    @DisplayName("T3.6b/OQ-6/D3-1/F1.8c: technician taken, a second one is free -> 201, technician replaced, same bay")
    void secondTechnicianTakesOver() throws Exception {
      long tech1 = fx.technician("Tech 1", fx.generalSkill);
      long tech2 = fx.technician("Tech 2", fx.generalSkill);
      long bay1 = fx.bay("Bay 1", "GENERAL");
      long bay2 = fx.bay("Bay 2", "GENERAL");
      competitorBeforeFirstAttempt(tech1, bay2, fx.vehicle2);

      MockHttpServletResponse r = book(fx.vehicle1, fx.oil, fx.london, START).andReturn().getResponse();

      assertThat(r.getStatus()).as("F1.9 201 after the retry").isEqualTo(201);
      assertThat(((Number) JsonPath.read(r.getContentAsString(), "$.technician.id")).longValue())
          .as("F1.8c technician replaced").isEqualTo(tech2);
      assertThat(((Number) JsonPath.read(r.getContentAsString(), "$.serviceBay.id")).longValue())
          .as("F1.8c bay kept").isEqualTo(bay1);
      assertThat(attempts.attempts()).as("F1.8c two attempts, only the technician changed")
          .containsExactly(new Attempt(1, tech1, bay1), new Attempt(2, tech2, bay1));
      assertThat(attempts.clashes()).containsExactly(new Clash(1, ResourceClash.TECHNICIAN));
      assertThat(confirmedOverlapping()).as("competitor + ours").isEqualTo(2);
    }

    @Test
    @DisplayName("T3.6/OQ-6/D3-1/F1.8d: bay taken, a second bay is free -> 201, bay replaced, same technician")
    void secondBayTakesOver() throws Exception {
      long tech1 = fx.technician("Tech 1", fx.generalSkill);
      long tech2 = fx.technician("Tech 2", fx.generalSkill);
      long bay1 = fx.bay("Bay 1", "GENERAL");
      long bay2 = fx.bay("Bay 2", "GENERAL");
      // Same bay, other technician and vehicle: only appointment_bay_no_overlap can fire.
      competitorBeforeFirstAttempt(tech2, bay1, fx.vehicle2);

      MockHttpServletResponse r = book(fx.vehicle1, fx.oil, fx.london, START).andReturn().getResponse();

      assertThat(r.getStatus()).as("F1.9 201 after the retry").isEqualTo(201);
      assertThat(attempts.attempts()).as("F1.8d two attempts, only the bay changed")
          .containsExactly(new Attempt(1, tech1, bay1), new Attempt(2, tech1, bay2));
      assertThat(attempts.clashes()).containsExactly(new Clash(1, ResourceClash.BAY));
    }

    @Test
    @DisplayName("T3.6c/OQ-20/F1.8b: same vehicle booked meanwhile -> 409 VEHICLE_ALREADY_BOOKED + id, no retry")
    void sameVehicle() throws Exception {
      fx.technician("Tech 1", fx.generalSkill);
      long tech2 = fx.technician("Tech 2", fx.generalSkill);
      fx.bay("Bay 1", "GENERAL");
      long bay2 = fx.bay("Bay 2", "GENERAL");
      // Same vehicle, other technician and bay: only appointment_vehicle_no_overlap can fire.
      AtomicLong competitor = competitorBeforeFirstAttempt(tech2, bay2, fx.vehicle1);

      MockHttpServletResponse r = book(fx.vehicle1, fx.oil, fx.london, START).andReturn().getResponse();

      assertThat(r.getStatus()).as("F1.8b 409").isEqualTo(409);
      assertThat((List<String>) JsonPath.read(r.getContentAsString(), "$.reasons"))
          .as("F1.8b reason").containsExactly("VEHICLE_ALREADY_BOOKED");
      assertThat(((Number) JsonPath.read(r.getContentAsString(), "$.conflictingAppointmentId")).longValue())
          .as("OQ-20 the competitor's id").isEqualTo(competitor.get());
      assertThat(attempts.attempts()).as("OQ-20 no retry: attempt count = 1").hasSize(1);
      assertThat(attempts.clashes()).containsExactly(new Clash(1, ResourceClash.VEHICLE));
      assertThat((List<String>) JsonPath.read(r.getContentAsString(), "$.suggestedStartTimes[*].startTime"))
          .as("D4-5/F5 the race-path vehicle clash also carries suggestions, avoiding the vehicle's new appointment")
          .containsExactly("2027-01-05T10:00:00Z", "2027-01-05T10:15:00Z", "2027-01-05T10:30:00Z");
    }

    @Test
    @DisplayName("T4.4/D4-5/F5: a forced SLOT_TAKEN_CONCURRENTLY also carries suggestedStartTimes, computed after the "
        + "loop, and booking the first one succeeds")
    void raceCarriesSuggestions() throws Exception {
      long tech = fx.technician("Only technician", fx.generalSkill);
      fx.bay("Bay 1", "GENERAL");
      long bay2 = fx.bay("Bay 2", "GENERAL");
      competitorBeforeFirstAttempt(tech, bay2, fx.vehicle2);

      MockHttpServletResponse r = book(fx.vehicle1, fx.oil, fx.london, START).andReturn().getResponse();

      assertThat((List<String>) JsonPath.read(r.getContentAsString(), "$.reasons"))
          .containsExactly("SLOT_TAKEN_CONCURRENTLY");
      List<String> suggested = JsonPath.read(r.getContentAsString(), "$.suggestedStartTimes[*].startTime");
      assertThat(suggested).as("F5 the technician is busy 09:00-10:00 now, so the next three start at 10:00")
          .containsExactly("2027-01-05T10:00:00Z", "2027-01-05T10:15:00Z", "2027-01-05T10:30:00Z");

      attempts.reset();
      assertThat(book(fx.vehicle1, fx.oil, fx.london, suggested.getFirst()).andReturn().getResponse().getStatus())
          .as("F5 the first suggestion books").isEqualTo(201);
    }

    /** Commits a CONFIRMED appointment for the same slot (own auto-commit statement) just before attempt 1. */
    private AtomicLong competitorBeforeFirstAttempt(long technician, long bay, long vehicle) {
      AtomicLong id = new AtomicLong();
      attempts.beforeInsertDo((attempt, technicianId, bayId) -> {
        if (attempt == 1) {
          id.set(fx.confirmed(technician, bay, vehicle, START, END));
        }
      });
      return id;
    }
  }

  private long confirmedOverlapping() {
    return jdbc.queryForObject("""
        SELECT count(*) FROM appointment
        WHERE status = 'CONFIRMED'
          AND tstzrange(start_at, end_at, '[)') && tstzrange(?::timestamptz, ?::timestamptz, '[)')""",
        Long.class, START, END);
  }
}
