package vuluu.com.keyloopservicescheduler.booking.service;

import java.util.List;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import vuluu.com.keyloopservicescheduler.booking.web.dto.AppointmentResponse;
import vuluu.com.keyloopservicescheduler.booking.web.dto.CreateAppointmentRequest;
import vuluu.com.keyloopservicescheduler.common.web.dto.StartTimeResponse;
import vuluu.com.keyloopservicescheduler.common.error.BusinessException;
import vuluu.com.keyloopservicescheduler.common.error.ErrorCode;
import vuluu.com.keyloopservicescheduler.common.error.Resource;
import vuluu.com.keyloopservicescheduler.domain.Appointment;
import vuluu.com.keyloopservicescheduler.domain.AppointmentRepository;
import vuluu.com.keyloopservicescheduler.domain.AppointmentStatus;
import vuluu.com.keyloopservicescheduler.domain.BayType;
import vuluu.com.keyloopservicescheduler.domain.CustomerRepository;
import vuluu.com.keyloopservicescheduler.domain.Dealership;
import vuluu.com.keyloopservicescheduler.domain.DealershipRepository;
import vuluu.com.keyloopservicescheduler.domain.ServiceBayRepository;
import vuluu.com.keyloopservicescheduler.domain.ServiceType;
import vuluu.com.keyloopservicescheduler.domain.ServiceTypeRepository;
import vuluu.com.keyloopservicescheduler.domain.TechnicianRepository;
import vuluu.com.keyloopservicescheduler.domain.Vehicle;
import vuluu.com.keyloopservicescheduler.domain.VehicleRepository;

/**
 * Booking flow F1 (REQ-1..REQ-3, T2.4; steps in docs/architecture/flows/f1-create-booking.md).
 *
 * <ol>
 *   <li>F1.3-F1.6, read-only transaction: load references (404), resolve the duration, validate the rules (400/422),
 *       pre-check availability. Not bookable -> 409 with every reason (OQ-6); nothing is written (REQ-3.3).</li>
 *   <li>F1.7-F1.8, own READ COMMITTED transaction per attempt: technician and bay picked by {@link CandidateOrdering}
 *       (OQ-8); lock the vehicle, technician and bay rows in that order (D3-3), insert and flush.</li>
 *   <li>F1.8a-F1.8f, retry (T3.1-T3.3): a concurrent booking that won between pre-check and insert is stopped by an
 *       exclusion constraint (REQ-2.8, SQLSTATE 23P01). {@link ExclusionViolationClassifier} names the constraint.
 *       Technician clash: re-query free technicians in a fresh read-only transaction (D3-1) and keep the bay. Bay
 *       clash: the same for bays, keep the technician. Vehicle clash: no retry, 409 VEHICLE_ALREADY_BOOKED with the
 *       overlapping id (OQ-20). Nothing left, or {@value #MAX_ATTEMPTS} attempts used: 409 SLOT_TAKEN_CONCURRENTLY
 *       (OQ-6). Deadlock 40P01 (two uncommitted conflicting inserts waiting on each other): retry with the same
 *       technician and bay (D3-2); with the D3-3 row locks this is only a safety net. Any other error is
 *       rethrown (500, OQ-8).</li>
 * </ol>
 *
 * <p>Not {@code @Transactional} on purpose: every attempt has its own transaction (OQ-17), so a failed insert never
 * poisons the next one.
 */
@Service
public class BookingService {

  /** Insert attempts in total, the first included (OQ-17; raised from 3 to 10 by D3-4). */
  static final int MAX_ATTEMPTS = 10;

  /** How many {@code suggestedStartTimes} a 409 carries (OQ-6, T4.4). */
  static final int SUGGESTION_COUNT = 3;

  private final DealershipRepository dealerships;
  private final ServiceTypeRepository serviceTypes;
  private final VehicleRepository vehicles;
  private final CustomerRepository customers;
  private final TechnicianRepository technicians;
  private final ServiceBayRepository bays;
  private final AppointmentRepository appointments;
  private final SchedulingDataLoader loader;
  private final SlotFinder slotFinder;
  private final BookingRules rules;
  private final AvailabilityChecker availability;
  private final CandidateOrdering ordering;
  private final AppointmentMapper mapper;
  private final BookingAttemptListener attemptListener;
  private final TransactionTemplate readTx;
  private final TransactionTemplate writeTx;

  public BookingService(
      DealershipRepository dealerships,
      ServiceTypeRepository serviceTypes,
      VehicleRepository vehicles,
      CustomerRepository customers,
      TechnicianRepository technicians,
      ServiceBayRepository bays,
      AppointmentRepository appointments,
      SchedulingDataLoader loader,
      SlotFinder slotFinder,
      BookingRules rules,
      AvailabilityChecker availability,
      CandidateOrdering ordering,
      AppointmentMapper mapper,
      BookingAttemptListener attemptListener,
      PlatformTransactionManager transactionManager) {
    this.dealerships = dealerships;
    this.serviceTypes = serviceTypes;
    this.vehicles = vehicles;
    this.customers = customers;
    this.technicians = technicians;
    this.bays = bays;
    this.appointments = appointments;
    this.loader = loader;
    this.slotFinder = slotFinder;
    this.rules = rules;
    this.availability = availability;
    this.ordering = ordering;
    this.mapper = mapper;
    this.attemptListener = attemptListener;
    this.readTx = new TransactionTemplate(transactionManager);
    this.readTx.setReadOnly(true);
    this.writeTx = new TransactionTemplate(transactionManager);
    this.writeTx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
  }

  /**
   * Books an appointment or throws {@link BusinessException}. Every NOT_BOOKABLE, from the pre-check (F1.6) or from
   * the retry loop (F1.8b, F1.8e), leaves through this one place and gets {@code suggestedStartTimes} (F5, OQ-6,
   * D4-5), computed in a fresh read-only transaction after every write transaction has ended, so no row lock is held.
   */
  public AppointmentResponse book(CreateAppointmentRequest request) {
    try {
      return bookOrRefuse(request);
    } catch (BusinessException e) {
      if (e.code() != ErrorCode.NOT_BOOKABLE) {
        throw e;
      }
      throw e.withSuggestedStartTimes(suggestions(request));
    }
  }

  /** F5.2-F5.4: the next {@value #SUGGESTION_COUNT} bookable starts after the desired one, for the same vehicle. */
  private List<StartTimeResponse> suggestions(CreateAppointmentRequest request) {
    return readTx.execute(status -> {
      SlotSearch search = loader.search(request.dealershipId(), request.serviceTypeId(), request.vehicleId());
      return slotFinder.suggestions(search, request.startTime().toInstant(), SUGGESTION_COUNT).stream()
          .map(mapper::toStartTime)
          .toList();
    });
  }

  private AppointmentResponse bookOrRefuse(CreateAppointmentRequest request) {
    Prepared prepared = readTx.execute(status -> prepare(request));
    AvailabilityResult pre = prepared.availability();
    if (!pre.bookable()) {
      throw BusinessException.notBookable(pre.reasons(), pre.conflictingAppointmentId());
    }
    long technicianId = ordering.technicians(pre.freeTechnicianIds()).getFirst();
    long bayId = ordering.bays(pre.freeBayIds()).getFirst();

    // Read back outside the retry: the booking is committed by now, so a failure here must never repeat the insert.
    return get(insertWithRetry(prepared, technicianId, bayId));
  }

  /** F1.8: up to {@value #MAX_ATTEMPTS} insert attempts; returns the id of the committed appointment. */
  private long insertWithRetry(Prepared prepared, long technicianId, long bayId) {
    for (int attempt = 1; ; attempt++) {
      attemptListener.beforeInsert(attempt, technicianId, bayId);
      ResourceClash clash;
      try {
        long tech = technicianId;
        long bay = bayId;
        return writeTx.execute(status -> insert(prepared, tech, bay));
      } catch (DataAccessException e) {
        // F1.8a: only 23P01 on one of our constraints (OQ-8) or 40P01 (D3-2) is handled; anything else is a 500.
        clash = ExclusionViolationClassifier.classify(e).orElseThrow(() -> e);
      }
      attemptListener.onClash(attempt, clash);
      switch (clash) {
        // F1.8b: the vehicle is already booked; another resource would not help (OQ-20).
        case VEHICLE -> throw vehicleAlreadyBooked(prepared);
        // F1.8c: replace only the technician, keep the bay (OQ-6, D3-1).
        case TECHNICIAN -> technicianId = replacement(attempt, () ->
            availability.freeTechnicianIds(prepared.dealershipId(), prepared.requiredSkillId(), prepared.slot()));
        // F1.8d: replace only the bay, keep the technician (OQ-6, D3-1).
        case BAY -> bayId = replacement(attempt, () ->
            availability.freeBayIds(prepared.dealershipId(), prepared.requiredBayType(), prepared.slot()));
        // F1.8f: deadlock, resource unknown: retry with the same ids (D3-2). Safety net only: the D3-3 row locks make
        // conflicting inserts queue, so a deadlock is not expected here.
        case DEADLOCK -> {
          if (attempt >= MAX_ATTEMPTS) {
            throw slotTakenConcurrently();
          }
        }
      }
    }
  }

  public AppointmentResponse get(long appointmentId) {
    return readTx.execute(status -> appointments.findDetailedById(appointmentId)
        .map(mapper::toResponse)
        .orElseThrow(() -> BusinessException.notFound(Resource.APPOINTMENT, appointmentId)));
  }

  private Prepared prepare(CreateAppointmentRequest request) {
    // BR-2 (REQ-1.3): unknown references -> 404, checked in this order.
    Dealership dealership = dealerships.findById(request.dealershipId())
        .orElseThrow(() -> BusinessException.notFound(Resource.DEALERSHIP, request.dealershipId()));
    ServiceType serviceType = serviceTypes.findById(request.serviceTypeId())
        .orElseThrow(() -> BusinessException.notFound(Resource.SERVICE_TYPE, request.serviceTypeId()));
    Vehicle vehicle = vehicles.findById(request.vehicleId())
        .orElseThrow(() -> BusinessException.notFound(Resource.VEHICLE, request.vehicleId()));

    // BR-4 (OQ-4): duration and end computed here.
    // The lookups are shared with the slot engine, so listing and booking resolve the same duration and hours (D4-3).
    TimeSlot slot = BookingRules.slot(request.startTime(), dealership.zoneId(),
        loader.durationMinutes(dealership.getId(), serviceType));

    // BR-3, BR-5, BR-6.
    rules.validate(slot, loader.openingIntervals(dealership.getId()));

    // BR-7, BR-8, BR-9. G3: any vehicle may be booked at any dealership.
    AvailabilityResult result = availability.check(dealership.getId(), serviceType, vehicle.getId(), slot);
    // BR-11 (OQ-14): the customer is the vehicle's owner now; the id is snapshotted on the appointment.
    return new Prepared(dealership.getId(), serviceType.getId(), serviceType.getRequiredSkill().getId(),
        serviceType.getRequiredBayType(), vehicle.getId(), vehicle.getOwner().getId(), slot, result);
  }

  private long insert(Prepared p, long technicianId, long bayId) {
    // F1.8-lock (D3-3): lock vehicle, technician, bay rows in this fixed order, so conflicting inserts queue here
    // and the loser gets a named 23P01 once the winner commits, instead of an insert/insert deadlock. Contention
    // only: the exclusion constraints stay the guard (OQ-17).
    vehicles.lockById(p.vehicleId());
    technicians.lockById(technicianId);
    bays.lockById(bayId);
    Appointment a = new Appointment();
    a.setDealership(dealerships.getReferenceById(p.dealershipId()));
    a.setServiceType(serviceTypes.getReferenceById(p.serviceTypeId()));
    a.setVehicle(vehicles.getReferenceById(p.vehicleId()));
    a.setCustomer(customers.getReferenceById(p.customerId()));
    a.setTechnician(technicians.getReferenceById(technicianId));
    a.setServiceBay(bays.getReferenceById(bayId));
    a.setStartAt(p.slot().startAt());
    a.setEndAt(p.slot().endAt());
    a.setStatus(AppointmentStatus.CONFIRMED);
    a.setCreatedAt(rules.now());
    // Flush so a constraint violation surfaces inside this attempt's transaction; book() catches it (T3.1).
    return appointments.saveAndFlush(a).getId();
  }

  /**
   * F1.8c/F1.8d: a candidate from a fresh read-only re-query (D3-1: the pre-check list is stale during a race),
   * picked by {@link CandidateOrdering#replacement} (D3-4). F1.8e: no attempt left, or nothing free -> 409
   * SLOT_TAKEN_CONCURRENTLY (OQ-6, OQ-17).
   */
  private long replacement(int attempt, Supplier<List<Long>> freeIds) {
    if (attempt >= MAX_ATTEMPTS) {
      throw slotTakenConcurrently();
    }
    List<Long> free = readTx.execute(status -> freeIds.get());
    if (free.isEmpty()) {
      throw slotTakenConcurrently();
    }
    return ordering.replacement(free);
  }

  private static BusinessException slotTakenConcurrently() {
    return BusinessException.notBookable(List.of(ErrorCode.SLOT_TAKEN_CONCURRENTLY), null);
  }

  /** F1.8b: the overlapping appointment is read in a fresh transaction, so it is the committed winner (OQ-20). */
  private BusinessException vehicleAlreadyBooked(Prepared p) {
    List<Long> overlapping = readTx.execute(status -> availability.vehicleConflictIds(p.vehicleId(), p.slot()));
    return BusinessException.notBookable(List.of(ErrorCode.VEHICLE_ALREADY_BOOKED),
        overlapping.isEmpty() ? null : overlapping.getFirst());
  }

  private record Prepared(
      long dealershipId, long serviceTypeId, long requiredSkillId, BayType requiredBayType, long vehicleId,
      long customerId, TimeSlot slot, AvailabilityResult availability) {
  }
}
