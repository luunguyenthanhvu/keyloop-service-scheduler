package vuluu.com.keyloopservicescheduler.booking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;
import static vuluu.com.keyloopservicescheduler.booking.service.TestEntities.bay;
import static vuluu.com.keyloopservicescheduler.booking.service.TestEntities.customer;
import static vuluu.com.keyloopservicescheduler.booking.service.TestEntities.dealership;
import static vuluu.com.keyloopservicescheduler.booking.service.TestEntities.hours;
import static vuluu.com.keyloopservicescheduler.booking.service.TestEntities.serviceType;
import static vuluu.com.keyloopservicescheduler.booking.service.TestEntities.skill;
import static vuluu.com.keyloopservicescheduler.booking.service.TestEntities.technician;
import static vuluu.com.keyloopservicescheduler.booking.service.TestEntities.vehicle;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.quality.Strictness;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;
import vuluu.com.keyloopservicescheduler.booking.web.dto.AppointmentResponse;
import vuluu.com.keyloopservicescheduler.booking.web.dto.CreateAppointmentRequest;
import vuluu.com.keyloopservicescheduler.common.config.TransactionConfig;
import vuluu.com.keyloopservicescheduler.common.error.BusinessException;
import vuluu.com.keyloopservicescheduler.common.error.ErrorCode;
import vuluu.com.keyloopservicescheduler.domain.Appointment;
import vuluu.com.keyloopservicescheduler.domain.AppointmentRepository;
import vuluu.com.keyloopservicescheduler.domain.AppointmentStatus;
import vuluu.com.keyloopservicescheduler.domain.BayType;
import vuluu.com.keyloopservicescheduler.domain.Customer;
import vuluu.com.keyloopservicescheduler.domain.CustomerRepository;
import vuluu.com.keyloopservicescheduler.domain.Dealership;
import vuluu.com.keyloopservicescheduler.domain.DealershipOpeningHoursRepository;
import vuluu.com.keyloopservicescheduler.domain.DealershipRepository;
import vuluu.com.keyloopservicescheduler.domain.DealershipServiceDuration;
import vuluu.com.keyloopservicescheduler.domain.DealershipServiceDurationId;
import vuluu.com.keyloopservicescheduler.domain.DealershipServiceDurationRepository;
import vuluu.com.keyloopservicescheduler.domain.IdempotencyKey;
import vuluu.com.keyloopservicescheduler.domain.IdempotencyKeyRepository;
import vuluu.com.keyloopservicescheduler.domain.ServiceBayRepository;
import vuluu.com.keyloopservicescheduler.domain.ServiceType;
import vuluu.com.keyloopservicescheduler.domain.ServiceTypeRepository;
import vuluu.com.keyloopservicescheduler.domain.TechnicianRepository;
import vuluu.com.keyloopservicescheduler.domain.TechnicianShiftRepository;
import vuluu.com.keyloopservicescheduler.domain.Vehicle;
import vuluu.com.keyloopservicescheduler.domain.VehicleRepository;

/**
 * BookingService (T2.4, flow F1) with mocked repositories, no database. Real BookingRules (fixed clock),
 * ByIdCandidateOrdering and AppointmentMapper; the availability pre-check is mocked to drive each branch.
 * Now = Mon 2027-01-04 00:00Z; London (= UTC in January), Mon-Fri 08:00-17:00.
 */
class BookingServiceTest {

  static final Instant NOW = Instant.parse("2027-01-04T00:00:00Z");
  static final OffsetDateTime TUE_0900 = OffsetDateTime.parse("2027-01-05T09:00:00Z");

  final DealershipRepository dealerships = lenientMock(DealershipRepository.class);
  final ServiceTypeRepository serviceTypes = lenientMock(ServiceTypeRepository.class);
  final VehicleRepository vehicles = lenientMock(VehicleRepository.class);
  final CustomerRepository customers = lenientMock(CustomerRepository.class);
  final TechnicianRepository technicians = lenientMock(TechnicianRepository.class);
  final ServiceBayRepository bays = lenientMock(ServiceBayRepository.class);
  final AppointmentRepository appointments = lenientMock(AppointmentRepository.class);
  final DealershipOpeningHoursRepository openingHours = lenientMock(DealershipOpeningHoursRepository.class);
  final DealershipServiceDurationRepository overrides = lenientMock(DealershipServiceDurationRepository.class);
  final TechnicianShiftRepository shiftTimes = lenientMock(TechnicianShiftRepository.class);
  /** Phase 6 (T6.2): unstubbed (no key row) except in {@link KeyRecheck}; the other key paths are in IdempotencyApiIT. */
  final IdempotencyKeyRepository idempotencyKeys = lenientMock(IdempotencyKeyRepository.class);
  final AvailabilityChecker availability = lenientMock(AvailabilityChecker.class);
  final PlatformTransactionManager txManager = lenientMock(PlatformTransactionManager.class);
  final BookingAttemptListener listener = lenientMock(BookingAttemptListener.class);

  BookingService service;
  /** The booking meters (D5-4, D5-5, D5-10); fresh for every test. */
  final SimpleMeterRegistry meters = new SimpleMeterRegistry();

  final Dealership london = dealership(1, "London", "Europe/London");
  final ServiceType oil = serviceType(10, "OIL", 60, skill(100, "GEN"), BayType.GENERAL);
  final Customer owner = customer(50, "Owner");
  final Vehicle car = vehicle(20, owner);

  @BeforeEach
  void setUp() {
    BookingRules rules = new BookingRules(Clock.fixed(NOW, ZoneOffset.UTC));
    // Real data loader and slot engine on the same mocks: duration and opening hours come from the loader (D4-3);
    // the busy-time queries are unstubbed (empty), so every NOT_BOOKABLE here gets suggestedStartTimes [] (T4.4 is
    // tested at API level). Transaction templates with the production settings, on the mocked manager.
    // Phase 6 (T6.1): the shift repository is unstubbed (no row), so every technician works the opening hours (D6-1).
    SchedulingDataLoader loader = new SchedulingDataLoader(dealerships, serviceTypes, vehicles, openingHours, overrides,
        technicians, bays, appointments, shiftTimes);
    service = new BookingService(dealerships, serviceTypes, vehicles, customers, technicians, bays, appointments,
        idempotencyKeys, loader, new SlotFinder(loader, rules), rules, availability,
        new ByIdCandidateOrdering(), new AppointmentMapper(), listener, new BookingTelemetry(meters),
        TransactionConfig.readOnly(txManager), TransactionConfig.readCommitted(txManager));

    when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    when(dealerships.findById(1L)).thenReturn(Optional.of(london));
    when(serviceTypes.findById(10L)).thenReturn(Optional.of(oil));
    when(vehicles.findById(20L)).thenReturn(Optional.of(car));
    when(vehicles.existsById(20L)).thenReturn(true);
    when(overrides.findById(any())).thenReturn(Optional.empty());
    when(openingHours.findByDealershipId(1L)).thenReturn(List.of(
        hours(london, DayOfWeek.MONDAY, "08:00", "17:00"),
        hours(london, DayOfWeek.TUESDAY, "08:00", "17:00")));
    // getReferenceById: return a detached entity with the requested id.
    when(dealerships.getReferenceById(anyLong())).thenAnswer(i -> dealership(i.getArgument(0), "ref", "UTC"));
    when(serviceTypes.getReferenceById(anyLong()))
        .thenAnswer(i -> serviceType(i.getArgument(0), "ref", 60, null, null));
    when(vehicles.getReferenceById(anyLong())).thenAnswer(i -> vehicle(i.getArgument(0), null));
    when(customers.getReferenceById(anyLong())).thenAnswer(i -> customer(i.getArgument(0), "ref"));
    when(technicians.getReferenceById(anyLong())).thenAnswer(i -> technician(i.getArgument(0), london));
    when(bays.getReferenceById(anyLong())).thenAnswer(i -> bay(i.getArgument(0), london, BayType.GENERAL));
  }

  @Nested
  @DisplayName("REQ-1.3/BR-2: unknown references -> 404, nothing written")
  class NotFound {

    @Test
    @DisplayName("REQ-1.3: unknown dealership -> NOT_FOUND 'Dealership 9'")
    void unknownDealership() {
      when(dealerships.findById(9L)).thenReturn(Optional.empty());
      assertNotFound(request(20, 10, 9), "Dealership 9 does not exist");
    }

    @Test
    @DisplayName("REQ-1.3: unknown service type -> NOT_FOUND 'Service type 9'")
    void unknownServiceType() {
      when(serviceTypes.findById(9L)).thenReturn(Optional.empty());
      assertNotFound(request(20, 9, 1), "Service type 9 does not exist");
    }

    @Test
    @DisplayName("REQ-1.3: unknown vehicle -> NOT_FOUND 'Vehicle 9'")
    void unknownVehicle() {
      when(vehicles.findById(9L)).thenReturn(Optional.empty());
      assertNotFound(request(9, 10, 1), "Vehicle 9 does not exist");
    }

    @Test
    @DisplayName("BR-2: fixed order - with everything unknown the dealership is reported first")
    void dealershipCheckedFirst() {
      when(dealerships.findById(9L)).thenReturn(Optional.empty());
      when(serviceTypes.findById(8L)).thenReturn(Optional.empty());
      when(vehicles.findById(7L)).thenReturn(Optional.empty());
      assertNotFound(request(7, 8, 9), "Dealership 9 does not exist");
    }

    private void assertNotFound(CreateAppointmentRequest request, String detail) {
      assertThatThrownBy(() -> service.book(request))
          .isInstanceOf(BusinessException.class)
          .hasMessage(detail)
          .extracting(e -> ((BusinessException) e).code()).isEqualTo(ErrorCode.NOT_FOUND);
      verify(availability, never()).check(anyLong(), any(), anyLong(), any());
      verify(appointments, never()).saveAndFlush(any());
    }
  }

  @Nested
  @DisplayName("BR-3/BR-5/BR-6: rule violations stop before the availability check")
  class Rules {

    @Test
    @DisplayName("BR-3/OQ-5/REQ-3.3: off-grid -> START_TIME_NOT_ON_GRID; no pre-check, no insert")
    void offGrid() {
      assertRefused(request(20, 10, 1, "2027-01-05T09:10:00Z"), ErrorCode.START_TIME_NOT_ON_GRID);
    }

    @Test
    @DisplayName("BR-6/OQ-3: closed day -> OUTSIDE_OPENING_HOURS; hours come from the repository")
    void closedDay() {
      assertRefused(request(20, 10, 1, "2027-01-09T09:00:00Z"), ErrorCode.OUTSIDE_OPENING_HOURS);
      verify(openingHours).findByDealershipId(1L);
    }

    @Test
    @DisplayName("BR-5/OQ-21: past -> START_TIME_IN_PAST")
    void past() {
      assertRefused(request(20, 10, 1, "2027-01-01T09:00:00Z"), ErrorCode.START_TIME_IN_PAST);
    }

    private void assertRefused(CreateAppointmentRequest request, ErrorCode code) {
      assertThatThrownBy(() -> service.book(request))
          .isInstanceOf(BusinessException.class)
          .extracting(e -> ((BusinessException) e).code()).isEqualTo(code);
      verify(availability, never()).check(anyLong(), any(), anyLong(), any());
      verify(appointments, never()).saveAndFlush(any());
    }
  }

  @Nested
  @DisplayName("BR-4/OQ-4: duration resolved by the server")
  class Duration {

    @Test
    @DisplayName("OQ-4: no override -> default 60 min; pre-check slot is 09:00-10:00")
    void defaultDuration() {
      ArgumentCaptor<TimeSlot> slot = preCheckReturns(free());
      bookSuccessfully();
      assertThat(slot.getValue().endAt()).isEqualTo(Instant.parse("2027-01-05T10:00:00Z"));
      verify(overrides).findById(new DealershipServiceDurationId(1L, 10L));
    }

    @Test
    @DisplayName("OQ-4: override 150 min wins; pre-check slot and inserted end are 09:00-11:30")
    void overrideDuration() {
      DealershipServiceDuration override = new DealershipServiceDuration();
      override.setDurationMinutes(150);
      when(overrides.findById(new DealershipServiceDurationId(1L, 10L))).thenReturn(Optional.of(override));
      ArgumentCaptor<TimeSlot> slot = preCheckReturns(free());

      Appointment inserted = bookSuccessfully();

      assertThat(slot.getValue().endAt()).isEqualTo(Instant.parse("2027-01-05T11:30:00Z"));
      assertThat(inserted.getEndAt()).isEqualTo(Instant.parse("2027-01-05T11:30:00Z"));
    }
  }

  @Nested
  @DisplayName("OQ-6/OQ-20/REQ-3.3: not bookable -> 409, nothing written, only read-only transactions")
  class NotBookable {

    @Test
    @DisplayName("OQ-6/OQ-20/REQ-3.3: every reason and conflictingAppointmentId; no insert")
    void refusedWithAllReasons() {
      preCheckReturns(new AvailabilityResult(List.of(), List.of(), List.of(77L)));

      assertThatThrownBy(() -> service.book(request(20, 10, 1)))
          .isInstanceOfSatisfying(BusinessException.class, e -> {
            assertThat(e.code()).isEqualTo(ErrorCode.NOT_BOOKABLE);
            assertThat(e.reasons()).containsExactly(ErrorCode.NO_QUALIFIED_TECHNICIAN_AVAILABLE,
                ErrorCode.NO_BAY_AVAILABLE, ErrorCode.VEHICLE_ALREADY_BOOKED);
            assertThat(e.conflictingAppointmentId()).isEqualTo(77L);
          });
      verify(appointments, never()).saveAndFlush(any());
      ArgumentCaptor<TransactionDefinition> tx = ArgumentCaptor.forClass(TransactionDefinition.class);
      verify(txManager, atLeastOnce()).getTransaction(tx.capture());
      assertThat(tx.getAllValues()).allMatch(TransactionDefinition::isReadOnly);
    }

    @Test
    @DisplayName("D5-4/D5-11: suggestions fail on a temporary DB error -> outcome error{SERVICE_UNAVAILABLE}, once")
    void suggestionsFailOnTemporaryDbError() {
      preCheckReturns(new AvailabilityResult(List.of(), List.of(3L), List.of()));
      // The pre-check passed; the suggestion lookup (SchedulingDataLoader.search) then cannot reach the database.
      when(vehicles.existsById(20L)).thenThrow(new DataAccessResourceFailureException("db down"));

      assertThatThrownBy(() -> service.book(request(20, 10, 1)))
          .isInstanceOf(DataAccessResourceFailureException.class);

      assertThat(outcomes()).containsExactly(entry("error/SERVICE_UNAVAILABLE", 1.0));
    }
  }

  @Nested
  @DisplayName("T6.2/D6-12: a keyed request that ends NOT_BOOKABLE reads its key once more before the 409 (F5.2a)")
  class KeyRecheck {

    static final String KEY = "retry-key-1";

    /** The pre-check sees the vehicle booked by appointment 77: the twin with the same key, committed after F1.2a. */
    @BeforeEach
    void twinCommittedAfterTheFirstLookup() {
      preCheckReturns(new AvailabilityResult(List.of(1L), List.of(2L), List.of(77L)));
      when(appointments.findDetailedById(77L)).thenReturn(Optional.of(stored(77, 1, 2)));
    }

    private IdempotencyKey committed(String requestHash) {
      IdempotencyKey row = IdempotencyKey.pending(KEY, requestHash, NOW);
      row.complete(77L);
      return row;
    }

    @Test
    @DisplayName("D6-12: first lookup empty, second returns the key row with the same hash -> replay of 77, no 409, "
        + "no suggestions, no insert, outcome replayed")
    void secondLookupReplays() {
      when(idempotencyKeys.findById(KEY)).thenReturn(Optional.empty())
          .thenReturn(Optional.of(committed(RequestHash.of(request(20, 10, 1)))));

      BookingResult result = service.book(request(20, 10, 1), KEY);

      assertThat(result.replayed()).isTrue();
      assertThat(result.appointment().id()).isEqualTo(77L);
      verify(idempotencyKeys, times(2)).findById(KEY);
      verify(appointments, never()).saveAndFlush(any());
      // The suggestion search (SchedulingDataLoader.search) is the only caller of existsById: never reached.
      verify(vehicles, never()).existsById(anyLong());
      assertThat(outcomes()).containsExactly(entry("replayed/none", 1.0));
    }

    @Test
    @DisplayName("D6-12: second lookup finds the key with a different hash -> 422 IDEMPOTENCY_KEY_REUSED, not the 409")
    void secondLookupDifferentHash() {
      when(idempotencyKeys.findById(KEY)).thenReturn(Optional.empty())
          .thenReturn(Optional.of(committed(RequestHash.of(request(20, 10, 1, "2027-01-05T11:00:00Z")))));

      assertThatThrownBy(() -> service.book(request(20, 10, 1), KEY))
          .isInstanceOfSatisfying(BusinessException.class,
              e -> assertThat(e.code()).isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REUSED));
      assertThat(outcomes()).containsExactly(entry("rejected/IDEMPOTENCY_KEY_REUSED", 1.0));
    }

    @Test
    @DisplayName("D6-12: both lookups empty -> the 409 NOT_BOOKABLE as without a key, with its suggestions")
    void stillNoKeyRefuses() {
      when(idempotencyKeys.findById(KEY)).thenReturn(Optional.empty());

      assertThatThrownBy(() -> service.book(request(20, 10, 1), KEY))
          .isInstanceOfSatisfying(BusinessException.class, e -> {
            assertThat(e.code()).isEqualTo(ErrorCode.NOT_BOOKABLE);
            assertThat(e.reasons()).containsExactly(ErrorCode.VEHICLE_ALREADY_BOOKED);
            assertThat(e.suggestedStartTimes()).isNotNull();
          });
      verify(idempotencyKeys, times(2)).findById(KEY);
      verify(appointments, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("D6-12: without a key nothing is looked up")
    void noKeyNoLookup() {
      assertThatThrownBy(() -> service.book(request(20, 10, 1))).isInstanceOf(BusinessException.class);
      verify(idempotencyKeys, never()).findById(any());
    }
  }

  @Nested
  @DisplayName("REQ-3.1/OQ-8/OQ-14/OQ-17: confirmed booking")
  class Confirmed {

    @Test
    @DisplayName("REQ-3.1/OQ-8/OQ-14: lowest free technician and bay id; row links owner, vehicle, tech, bay")
    void insertsTheRightRow() {
      preCheckReturns(new AvailabilityResult(List.of(9L, 4L, 6L), List.of(8L, 3L), List.of()));

      Appointment a = bookSuccessfully();

      assertThat(a.getTechnician().getId()).as("OQ-8 lowest technician id").isEqualTo(4L);
      assertThat(a.getServiceBay().getId()).as("OQ-8 lowest bay id").isEqualTo(3L);
      assertThat(a.getCustomer().getId()).as("OQ-14 customer = vehicle owner").isEqualTo(50L);
      assertThat(a.getVehicle().getId()).isEqualTo(20L);
      assertThat(a.getDealership().getId()).isEqualTo(1L);
      assertThat(a.getServiceType().getId()).isEqualTo(10L);
      assertThat(a.getStartAt()).isEqualTo(TUE_0900.toInstant());
      assertThat(a.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
      assertThat(a.getCreatedAt()).as("OQ-21 createdAt from the injected clock").isEqualTo(NOW);
    }

    @Test
    @DisplayName("OQ-17: the insert runs in a READ COMMITTED, read-write transaction; the pre-check read-only")
    void transactions() {
      preCheckReturns(free());
      bookSuccessfully();

      ArgumentCaptor<TransactionDefinition> tx = ArgumentCaptor.forClass(TransactionDefinition.class);
      verify(txManager, atLeastOnce()).getTransaction(tx.capture());
      assertThat(tx.getAllValues()).anySatisfy(d -> {
        assertThat(d.isReadOnly()).isFalse();
        assertThat(d.getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
      });
      assertThat(tx.getAllValues().getFirst().isReadOnly()).as("F1.3-F1.6 run read-only").isTrue();
    }

    @Test
    @DisplayName("D3-3: vehicle, technician and bay rows are locked in that order, before the insert")
    void locksInFixedOrderBeforeInsert() {
      preCheckReturns(free());
      bookSuccessfully();

      InOrder order = inOrder(vehicles, technicians, bays, appointments);
      order.verify(vehicles).lockById(20L);
      order.verify(technicians).lockById(1L);
      order.verify(bays).lockById(2L);
      order.verify(appointments).saveAndFlush(any());
    }

    @Test
    @DisplayName("REQ-3.4: the response is re-read by id after the insert")
    void responseReadBack() {
      preCheckReturns(free());
      bookSuccessfully();
      verify(appointments).findDetailedById(123L);
    }
  }

  @Nested
  @DisplayName("T3.1-T3.3/OQ-6/OQ-8/OQ-17/OQ-20: a clash at insert time is mapped and retried")
  class Retry {

    @BeforeEach
    void freeAtPreCheck() {
      preCheckReturns(new AvailabilityResult(List.of(4L, 9L), List.of(3L, 8L), List.of()));
    }

    @Test
    @DisplayName("OQ-6/D3-1: technician clash -> fresh re-query, new technician, same bay; own tx per attempt")
    void technicianClashReplacesOnlyTheTechnician() {
      when(availability.freeTechnicianIds(eq(1L), eq(100L), any())).thenReturn(List.of(11L));
      ArgumentCaptor<Appointment> saved = clashThenSave(ResourceClash.TECHNICIAN);

      service.book(request(20, 10, 1));

      assertThat(saved.getAllValues()).extracting(a -> a.getTechnician().getId()).containsExactly(4L, 11L);
      assertThat(saved.getAllValues()).extracting(a -> a.getServiceBay().getId()).containsExactly(3L, 3L);
      verify(availability, never()).freeBayIds(anyLong(), any(), any());
      verify(listener).beforeInsert(1, 4L, 3L);
      verify(listener).onClash(1, ResourceClash.TECHNICIAN);
      verify(listener).beforeInsert(2, 11L, 3L);
      ArgumentCaptor<TransactionDefinition> tx = ArgumentCaptor.forClass(TransactionDefinition.class);
      verify(txManager, atLeastOnce()).getTransaction(tx.capture());
      assertThat(tx.getAllValues()).filteredOn(d -> !d.isReadOnly())
          .as("OQ-17 one READ COMMITTED write transaction per attempt").hasSize(2)
          .allMatch(d -> d.getIsolationLevel() == TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @Test
    @DisplayName("OQ-6/D3-1: bay clash -> fresh re-query of bays, same technician")
    void bayClashReplacesOnlyTheBay() {
      when(availability.freeBayIds(eq(1L), eq(BayType.GENERAL), any())).thenReturn(List.of(15L));
      ArgumentCaptor<Appointment> saved = clashThenSave(ResourceClash.BAY);

      service.book(request(20, 10, 1));

      assertThat(saved.getAllValues()).extracting(a -> a.getTechnician().getId()).containsExactly(4L, 4L);
      assertThat(saved.getAllValues()).extracting(a -> a.getServiceBay().getId()).containsExactly(3L, 15L);
      verify(availability, never()).freeTechnicianIds(anyLong(), anyLong(), any());
    }

    @Test
    @DisplayName("D5-10: technician clash, then the replacement lookup fails -> the conflict is still counted once")
    void technicianClashCountedWhenLookupFails() {
      when(availability.freeTechnicianIds(anyLong(), anyLong(), any()))
          .thenThrow(new DataAccessResourceFailureException("db down"));
      when(appointments.saveAndFlush(any())).thenThrow(clash(ResourceClash.TECHNICIAN));

      assertThatThrownBy(() -> service.book(request(20, 10, 1)))
          .isInstanceOf(DataAccessResourceFailureException.class);

      assertThat(conflicts()).containsExactly(entry("technician", 1.0));
      // D5-11: the outcome uses the same rule as the HTTP status (503).
      assertThat(outcomes()).containsExactly(entry("error/SERVICE_UNAVAILABLE", 1.0));
    }

    @Test
    @DisplayName("D5-10: bay clash, then the replacement lookup fails with a bug -> counted once, outcome 500")
    void bayClashCountedWhenLookupFails() {
      when(availability.freeBayIds(anyLong(), any(), any())).thenThrow(new IllegalStateException("bug"));
      when(appointments.saveAndFlush(any())).thenThrow(clash(ResourceClash.BAY));

      assertThatThrownBy(() -> service.book(request(20, 10, 1))).isInstanceOf(IllegalStateException.class);

      assertThat(conflicts()).containsExactly(entry("bay", 1.0));
      assertThat(outcomes()).containsExactly(entry("error/INTERNAL_ERROR", 1.0));
    }

    @Test
    @DisplayName("OQ-6: technician clash and nobody left in the re-query -> SLOT_TAKEN_CONCURRENTLY after 1 attempt")
    void noReplacementLeft() {
      when(availability.freeTechnicianIds(anyLong(), anyLong(), any())).thenReturn(List.of());
      when(appointments.saveAndFlush(any())).thenThrow(clash(ResourceClash.TECHNICIAN));

      assertNotBookable(List.of(ErrorCode.SLOT_TAKEN_CONCURRENTLY), null);
      verify(appointments, times(1)).saveAndFlush(any());
    }

    @Test
    @DisplayName("OQ-17/D3-4: MAX_ATTEMPTS in total, then SLOT_TAKEN_CONCURRENTLY; no re-query after the last one")
    void attemptsExhausted() {
      when(availability.freeTechnicianIds(anyLong(), anyLong(), any())).thenReturn(List.of(11L), List.of(12L));
      when(appointments.saveAndFlush(any())).thenThrow(clash(ResourceClash.TECHNICIAN));

      assertNotBookable(List.of(ErrorCode.SLOT_TAKEN_CONCURRENTLY), null);
      verify(appointments, times(BookingService.MAX_ATTEMPTS)).saveAndFlush(any());
      verify(availability, times(BookingService.MAX_ATTEMPTS - 1)).freeTechnicianIds(anyLong(), anyLong(), any());
      verify(listener).onClash(BookingService.MAX_ATTEMPTS, ResourceClash.TECHNICIAN);
    }

    @Test
    @DisplayName("OQ-20: vehicle clash -> VEHICLE_ALREADY_BOOKED + id read afresh; no retry, no re-query")
    void vehicleClashIsNotRetried() {
      when(availability.vehicleConflictIds(eq(20L), any())).thenReturn(List.of(77L));
      when(appointments.saveAndFlush(any())).thenThrow(clash(ResourceClash.VEHICLE));

      assertNotBookable(List.of(ErrorCode.VEHICLE_ALREADY_BOOKED), 77L);
      verify(appointments, times(1)).saveAndFlush(any());
      verify(availability, never()).freeTechnicianIds(anyLong(), anyLong(), any());
      verify(availability, never()).freeBayIds(anyLong(), any(), any());
    }

    @Test
    @DisplayName("D3-2/F1.8f: deadlock 40P01 -> retried with the same technician and bay, no re-query")
    void deadlockRetriedWithSameIds() {
      ArgumentCaptor<Appointment> saved = clashThenSave(ResourceClash.DEADLOCK);

      service.book(request(20, 10, 1));

      assertThat(saved.getAllValues()).extracting(a -> a.getTechnician().getId()).containsExactly(4L, 4L);
      assertThat(saved.getAllValues()).extracting(a -> a.getServiceBay().getId()).containsExactly(3L, 3L);
      verify(listener).onClash(1, ResourceClash.DEADLOCK);
      verify(availability, never()).freeTechnicianIds(anyLong(), anyLong(), any());
      verify(availability, never()).freeBayIds(anyLong(), any(), any());
    }

    @Test
    @DisplayName("D3-2/OQ-17: deadlock on every attempt -> SLOT_TAKEN_CONCURRENTLY after MAX_ATTEMPTS")
    void deadlockExhaustsAttempts() {
      when(appointments.saveAndFlush(any())).thenThrow(clash(ResourceClash.DEADLOCK));

      assertNotBookable(List.of(ErrorCode.SLOT_TAKEN_CONCURRENTLY), null);
      verify(appointments, times(BookingService.MAX_ATTEMPTS)).saveAndFlush(any());
    }

    @Test
    @DisplayName("OQ-17: 40P01 while reading back a committed booking -> rethrown, the insert is not repeated")
    void readBackFailureDoesNotRepeatInsert() {
      when(appointments.saveAndFlush(any())).thenAnswer(i -> {
        Appointment a = i.getArgument(0);
        a.setId(123L);
        return a;
      });
      DataAccessException deadlock = clash(ResourceClash.DEADLOCK);
      when(appointments.findDetailedById(123L)).thenThrow(deadlock);

      assertThatThrownBy(() -> service.book(request(20, 10, 1))).isSameAs(deadlock);
      verify(appointments, times(1)).saveAndFlush(any());
      verify(listener, never()).onClash(anyInt(), any());
    }

    @Test
    @DisplayName("OQ-8: a violation that is not one of ours is rethrown as it is (500), not retried")
    void otherViolationRethrown() {
      DataIntegrityViolationException other = violation("23505", "vehicle_vin_key");
      when(appointments.saveAndFlush(any())).thenThrow(other);

      assertThatThrownBy(() -> service.book(request(20, 10, 1))).isSameAs(other);
      verify(appointments, times(1)).saveAndFlush(any());
      verify(listener, never()).onClash(anyInt(), any());
    }

    /** First saveAndFlush fails with {@code clash}, the second succeeds with id 123. */
    private ArgumentCaptor<Appointment> clashThenSave(ResourceClash clash) {
      ArgumentCaptor<Appointment> saved = ArgumentCaptor.forClass(Appointment.class);
      when(appointments.saveAndFlush(saved.capture())).thenThrow(clash(clash)).thenAnswer(i -> {
        Appointment a = i.getArgument(0);
        a.setId(123L);
        return a;
      });
      when(appointments.findDetailedById(123L)).thenAnswer(i -> Optional.of(stored(123L, 1L, 1L)));
      return saved;
    }

    private void assertNotBookable(List<ErrorCode> reasons, Long conflictingId) {
      assertThatThrownBy(() -> service.book(request(20, 10, 1)))
          .isInstanceOfSatisfying(BusinessException.class, e -> {
            assertThat(e.code()).isEqualTo(ErrorCode.NOT_BOOKABLE);
            assertThat(e.reasons()).containsExactlyElementsOf(reasons);
            assertThat(e.conflictingAppointmentId()).isEqualTo(conflictingId);
          });
    }
  }

  @Nested
  @DisplayName("GET by id (OQ-16)")
  class Get {

    @Test
    @DisplayName("OQ-16: unknown id -> NOT_FOUND 'Appointment 5'")
    void unknown() {
      when(appointments.findDetailedById(5L)).thenReturn(Optional.empty());
      assertThatThrownBy(() -> service.get(5L))
          .isInstanceOf(BusinessException.class).hasMessage("Appointment 5 does not exist");
    }

    @Test
    @DisplayName("OQ-16/REQ-3.4: known id -> mapped response")
    void known() {
      when(appointments.findDetailedById(5L)).thenReturn(Optional.of(stored(5L, 1L, 1L)));
      AppointmentResponse r = service.get(5L);
      assertThat(r.id()).isEqualTo(5L);
      assertThat(r.timeZone()).isEqualTo("Europe/London");
    }
  }

  // ---------------------------------------------------------------------------------------------

  /** Books TUE_0900 and returns the entity passed to saveAndFlush. */
  private Appointment bookSuccessfully() {
    ArgumentCaptor<Appointment> saved = ArgumentCaptor.forClass(Appointment.class);
    when(appointments.saveAndFlush(saved.capture())).thenAnswer(i -> {
      Appointment a = i.getArgument(0);
      a.setId(123L);
      return a;
    });
    when(appointments.findDetailedById(123L)).thenAnswer(i -> {
      Appointment a = saved.getValue();
      return Optional.of(stored(123L, a.getTechnician().getId(), a.getServiceBay().getId()));
    });

    AppointmentResponse response = service.book(request(20, 10, 1));

    assertThat(response.id()).isEqualTo(123L);
    return saved.getValue();
  }

  private ArgumentCaptor<TimeSlot> preCheckReturns(AvailabilityResult result) {
    ArgumentCaptor<TimeSlot> slot = ArgumentCaptor.forClass(TimeSlot.class);
    when(availability.check(eq(1L), eq(oil), eq(20L), slot.capture())).thenReturn(result);
    return slot;
  }

  private Appointment stored(long id, long technicianId, long bayId) {
    return TestEntities.appointment(id, london, oil, car, technician(technicianId, london),
        bay(bayId, london, BayType.GENERAL), "2027-01-05T09:00:00Z", "2027-01-05T10:00:00Z");
  }

  /** The exception Spring Data throws for each clash: 23P01 with the constraint name, or 40P01 for a deadlock. */
  private static DataAccessException clash(ResourceClash clash) {
    if (clash == ResourceClash.DEADLOCK) {
      return new CannotAcquireLockException("could not execute statement",
          new PSQLException(new ServerErrorMessage("SERROR\0C40P01\0Mdeadlock detected\0")));
    }
    return violation("23P01", clash.constraintName());
  }

  /** The chain Spring Data throws, with the PostgreSQL error fields the classifier reads. */
  private static DataIntegrityViolationException violation(String sqlState, String constraint) {
    PSQLException psql = new PSQLException(
        new ServerErrorMessage("SERROR\0C" + sqlState + "\0Mviolation\0n" + constraint + "\0"));
    return new DataIntegrityViolationException("could not execute statement", psql);
  }

  private static AvailabilityResult free() {
    return new AvailabilityResult(List.of(1L), List.of(2L), List.of());
  }

  private static CreateAppointmentRequest request(long vehicleId, long serviceTypeId, long dealershipId) {
    return request(vehicleId, serviceTypeId, dealershipId, TUE_0900.toString());
  }

  private static CreateAppointmentRequest request(long vehicleId, long serviceTypeId, long dealershipId,
      String start) {
    return new CreateAppointmentRequest(vehicleId, serviceTypeId, dealershipId, OffsetDateTime.parse(start));
  }

  private static <T> T lenientMock(Class<T> type) {
    return mock(type, withSettings().strictness(Strictness.LENIENT));
  }

  /** booking.conflict by resource tag, only the counters that moved (D5-10). */
  Map<String, Double> conflicts() {
    return meters.find(BookingTelemetry.CONFLICT).counters().stream()
        .collect(Collectors.toMap(c -> c.getId().getTag("resource"), Counter::count));
  }

  /** booking.outcome as "result/reason" (D5-4). */
  Map<String, Double> outcomes() {
    return meters.find(BookingTelemetry.OUTCOME).counters().stream()
        .collect(Collectors.toMap(c -> c.getId().getTag("result") + "/" + c.getId().getTag("reason"), Counter::count));
  }
}
