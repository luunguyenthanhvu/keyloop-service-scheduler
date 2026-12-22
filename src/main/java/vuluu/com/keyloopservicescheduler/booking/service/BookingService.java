package vuluu.com.keyloopservicescheduler.booking.service;

import io.micrometer.core.instrument.Timer;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import vuluu.com.keyloopservicescheduler.booking.service.BookingTelemetry.ConflictAction;
import vuluu.com.keyloopservicescheduler.booking.service.BookingTelemetry.Outcome;
import vuluu.com.keyloopservicescheduler.booking.web.dto.AppointmentResponse;
import vuluu.com.keyloopservicescheduler.booking.web.dto.CreateAppointmentRequest;
import vuluu.com.keyloopservicescheduler.common.web.dto.StartTimeResponse;
import vuluu.com.keyloopservicescheduler.common.config.TransactionConfig;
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
import vuluu.com.keyloopservicescheduler.domain.IdempotencyKey;
import vuluu.com.keyloopservicescheduler.domain.IdempotencyKeyRepository;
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
 * <p>Telemetry (OQ-24, T5.2, T5.3): {@link #book} records exactly one outcome per call (counter, timer, log line) in
 * its {@code finally}; every conflict in the insert loop is counted once as soon as it is classified (D5-10) and
 * logged once with the action taken ({@link BookingTelemetry}).
 *
 * <p>Not {@code @Transactional} on purpose: every attempt has its own transaction (OQ-17), so a failed insert never
 * poisons the next one.
 */
@Service
@RequiredArgsConstructor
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
  private final IdempotencyKeyRepository idempotencyKeys;
  private final SchedulingDataLoader loader;
  private final SlotFinder slotFinder;
  private final BookingRules rules;
  private final AvailabilityChecker availability;
  private final CandidateOrdering ordering;
  private final AppointmentMapper mapper;
  private final BookingAttemptListener attemptListener;
  private final BookingTelemetry telemetry;
  @Qualifier(TransactionConfig.READ_ONLY)
  private final TransactionTemplate readTx;
  /** One READ COMMITTED transaction per insert attempt (OQ-17). */
  @Qualifier(TransactionConfig.READ_COMMITTED)
  private final TransactionTemplate writeTx;

  /**
   * Books an appointment or throws {@link BusinessException}. Every NOT_BOOKABLE, from the pre-check (F1.6) or from
   * the retry loop (F1.8b, F1.8e), leaves through this one place and gets {@code suggestedStartTimes} (F5, OQ-6,
   * D4-5), computed in a fresh read-only transaction after every write transaction has ended, so no row lock is held.
   *
   * <p>Exactly one outcome is recorded per call (D5-4), in {@code finally}: confirmed; a {@link BusinessException}
   * (not bookable or rejected); any other exception, also one thrown while computing suggestions, as {@code error}
   * with the code {@link ErrorCode#forUnexpected} gives (the same rule the error handler uses for the HTTP status,
   * D5-11). The timer covers the whole call, suggestions included (D5-5).
   */
  public AppointmentResponse book(CreateAppointmentRequest request) {
    return book(request, null).appointment();
  }

  /**
   * {@link #book(CreateAppointmentRequest)} with an optional Idempotency-Key (OQ-18, T6.2, D6-4..D6-6). The key's
   * format is checked by the controller (400). With a key:
   *
   * <ul>
   *   <li>F1.2a: the key is already committed -> same request hash: the appointment as it is now, {@code replayed};
   *       different hash: 422 IDEMPOTENCY_KEY_REUSED. Nothing else is read or written.</li>
   *   <li>Otherwise the normal flow, and the key is written first in the successful insert attempt's transaction
   *       ({@link #insert}). A refused request (400/404/409/422) stores nothing, so the client can fix the request
   *       and retry with the same key (D6-5).</li>
   *   <li>F1.8g: a concurrent request committed the same key while this one ran: the attempt's key insert fails with
   *       23505 on idempotency_key_pk (after waiting for that request to commit), and this request replays it or
   *       gets 422 (D6-6).</li>
   *   <li>F5.2a (D6-12): the request ends as NOT_BOOKABLE -> the key is read once more before the 409, because a twin
   *       that committed after the F1.2a lookup but before the pre-check makes this request see its own booking as a
   *       conflict (VEHICLE_ALREADY_BOOKED). Same hash: replay; different: 422; still no key: the 409.</li>
   * </ul>
   *
   * <p>A replay is counted as {@code booking.outcome{result=replayed, reason=none}}, never as a second
   * {@code confirmed} (D6-6).
   */
  public BookingResult book(CreateAppointmentRequest request, String idempotencyKey) {
    Timer.Sample sample = telemetry.start();
    // Only an Error (not an Exception) leaves this unchanged; it is still counted, as a 500.
    Outcome outcome = Outcome.error(ErrorCode.INTERNAL_ERROR);
    try {
      Idempotency idempotency = idempotencyKey == null ? null
          : new Idempotency(idempotencyKey, RequestHash.of(request));
      Booked booked = bookWithSuggestions(request, idempotency);
      outcome = booked.replayed()
          ? Outcome.replayed(booked.response().id(), idempotencyKey)
          : Outcome.confirmed(booked.response().id(), booked.technicianId(), booked.bayId(), booked.attempts());
      return new BookingResult(booked.response(), booked.replayed());
    } catch (BusinessException e) {
      outcome = e.code() == ErrorCode.NOT_BOOKABLE
          ? Outcome.notBookable(e.reasons(), e.conflictingAppointmentId())
          : Outcome.rejected(e.code());
      throw e;
    } catch (RuntimeException e) {
      outcome = Outcome.error(ErrorCode.forUnexpected(e));
      throw e;
    } finally {
      telemetry.record(sample, outcome);
    }
  }

  /** The booking, or its refusal; a NOT_BOOKABLE refusal gets {@code suggestedStartTimes} here (F5, D4-5). */
  private Booked bookWithSuggestions(CreateAppointmentRequest request, Idempotency idempotency) {
    try {
      return bookOrRefuse(request, idempotency);
    } catch (BusinessException e) {
      if (e.code() != ErrorCode.NOT_BOOKABLE) {
        throw e;
      }
      // F5.2a (T6.2, D6-12): a request with the same key may have committed after the F1.2a lookup, so this request
      // saw its own twin as a conflict (typically VEHICLE_ALREADY_BOOKED at the pre-check). Read the key once more
      // before refusing: same hash -> replay, different -> 422. No transaction is open here.
      if (idempotency != null) {
        Optional<Booked> replay = replay(idempotency);
        if (replay.isPresent()) {
          return replay.get();
        }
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

  private Booked bookOrRefuse(CreateAppointmentRequest request, Idempotency idempotency) {
    // F1.2a (T6.2): a committed key -> replay or 422, before any other read.
    if (idempotency != null) {
      Optional<Booked> replay = replay(idempotency);
      if (replay.isPresent()) {
        return replay.get();
      }
    }
    Prepared prepared = readTx.execute(status -> prepare(request, idempotency));
    AvailabilityResult pre = prepared.availability();
    if (!pre.bookable()) {
      throw BusinessException.notBookable(pre.reasons(), pre.conflictingAppointmentId());
    }
    long technicianId = ordering.technicians(pre.freeTechnicianIds()).getFirst();
    long bayId = ordering.bays(pre.freeBayIds()).getFirst();

    // Read back outside the retry: the booking is committed by now, so a failure here must never repeat the insert.
    Optional<Inserted> inserted = insertWithRetry(prepared, technicianId, bayId);
    if (inserted.isEmpty()) {
      // F1.8g (D6-6): the same key was committed by a concurrent request; a committed key is always readable.
      return replay(idempotency).orElseThrow(() -> new IllegalStateException(
          "idempotency_key_pk was violated but no committed key row was found"));
    }
    Inserted done = inserted.get();
    return new Booked(get(done.appointmentId()), done.technicianId(), done.bayId(), done.attempts(), false);
  }

  /**
   * F1.2a / F1.8g (T6.2, D6-5, D6-6): the committed row of the key, if any, in a fresh read-only transaction. Same
   * request hash -> the appointment as it is now (CANCELLED after a cancel; the original 201 body is not stored);
   * different hash -> 422 IDEMPOTENCY_KEY_REUSED.
   */
  private Optional<Booked> replay(Idempotency idempotency) {
    return readTx.execute(status -> idempotencyKeys.findById(idempotency.key()).map(row -> {
      if (!row.getRequestHash().equals(idempotency.requestHash())) {
        throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
      }
      if (row.getAppointmentId() == null) {
        // V3 invariant: a committed row always has its appointment (key and appointment are one transaction).
        throw new IllegalStateException("committed idempotency key without an appointment");
      }
      AppointmentResponse appointment = appointments.findDetailedById(row.getAppointmentId())
          .map(mapper::toResponse)
          .orElseThrow(() -> new IllegalStateException("idempotency key points to a missing appointment"));
      return new Booked(appointment, appointment.technician().id(), appointment.serviceBay().id(), 0, true);
    }));
  }

  /**
   * F1.8: up to {@value #MAX_ATTEMPTS} insert attempts; returns the committed id, technician, bay and attempt, or empty
   * when a concurrent request committed the same Idempotency-Key first (F1.8g, T6.2).
   */
  private Optional<Inserted> insertWithRetry(Prepared prepared, long technicianId, long bayId) {
    for (int attempt = 1; ; attempt++) {
      attemptListener.beforeInsert(attempt, technicianId, bayId);
      ResourceClash clash;
      try {
        long tech = technicianId;
        long bay = bayId;
        int thisAttempt = attempt;
        long id = writeTx.execute(status -> insert(prepared, tech, bay, thisAttempt));
        return Optional.of(new Inserted(id, tech, bay, attempt));
      } catch (DataAccessException e) {
        // F1.8g (T6.2, D6-6): the key is the attempt's first write, so this fires before any resource conflict. Not
        // a resource conflict: no retry, not counted in booking.conflict.
        if (prepared.idempotency() != null && IdempotencyKeyConflict.isKeyTaken(e)) {
          return Optional.empty();
        }
        // F1.8a: only 23P01 on one of our constraints (OQ-8) or 40P01 (D3-2) is handled; anything else is a 500.
        clash = ExclusionViolationClassifier.classify(e).orElseThrow(() -> e);
      }
      attemptListener.onClash(attempt, clash);
      // D5-10: counted here, once, before any follow-up query can fail.
      telemetry.countConflict(clash);
      switch (clash) {
        // F1.8b: the vehicle is already booked; another resource would not help (OQ-20).
        case VEHICLE -> {
          telemetry.logConflict(attempt, clash, ConflictAction.GAVE_UP, null);
          throw vehicleAlreadyBooked(prepared);
        }
        // F1.8c: replace only the technician, keep the bay (OQ-6, D3-1). Only technicians on shift (T6.1); the
        // shifts loaded by the pre-check are reused, so the re-query costs no extra statement (D6-2).
        case TECHNICIAN -> technicianId = replaceOrGiveUp(attempt, clash, () -> prepared.shifts().onShift(
            availability.freeTechnicianIds(prepared.dealershipId(), prepared.requiredSkillId(), prepared.slot()),
            prepared.slot()));
        // F1.8d: replace only the bay, keep the technician (OQ-6, D3-1).
        case BAY -> bayId = replaceOrGiveUp(attempt, clash, () ->
            availability.freeBayIds(prepared.dealershipId(), prepared.requiredBayType(), prepared.slot()));
        // F1.8f: deadlock, resource unknown: retry with the same ids (D3-2). Safety net only: the D3-3 row locks make
        // conflicting inserts queue, so a deadlock is not expected here.
        case DEADLOCK -> {
          if (attempt >= MAX_ATTEMPTS) {
            telemetry.logConflict(attempt, clash, ConflictAction.GAVE_UP, null);
            throw slotTakenConcurrently();
          }
          telemetry.logConflict(attempt, clash, ConflictAction.RETRY_SAME, null);
        }
      }
    }
  }

  public AppointmentResponse get(long appointmentId) {
    return readTx.execute(status -> appointments.findDetailedById(appointmentId)
        .map(mapper::toResponse)
        .orElseThrow(() -> BusinessException.notFound(Resource.APPOINTMENT, appointmentId)));
  }

  private Prepared prepare(CreateAppointmentRequest request, Idempotency idempotency) {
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
    AvailabilityResult free = availability.check(dealership.getId(), serviceType, vehicle.getId(), slot);
    // T6.1 (OQ-11, D6-2): a free qualified technician counts only if the slot fits one of their shifts; one query. An
    // off-shift technician is "not available", so the reason stays NO_QUALIFIED_TECHNICIAN_AVAILABLE (D6-3).
    TechnicianShifts shifts = loader.shifts(dealership.getId());
    AvailabilityResult result = new AvailabilityResult(shifts.onShift(free.freeTechnicianIds(), slot),
        free.freeBayIds(), free.vehicleConflictIds());
    // BR-11 (OQ-14): the customer is the vehicle's owner now; the id is snapshotted on the appointment.
    return new Prepared(dealership.getId(), serviceType.getId(), serviceType.getRequiredSkill().getId(),
        serviceType.getRequiredBayType(), vehicle.getId(), vehicle.getOwner().getId(), slot, result, shifts,
        idempotency);
  }

  private long insert(Prepared p, long technicianId, long bayId, int attempt) {
    // F1.8-key (T6.2, D6-4, V3): with an Idempotency-Key, the key row is the attempt's FIRST write (appointment id
    // still null), so a second request with the same key waits on idempotency_key_pk before it takes any row lock,
    // then gets 23505 (F1.8g) or, if this attempt rolls back, inserts the key itself and books normally.
    IdempotencyKey key = null;
    if (p.idempotency() != null) {
      key = idempotencyKeys.saveAndFlush(
          IdempotencyKey.pending(p.idempotency().key(), p.idempotency().requestHash(), rules.now()));
      attemptListener.afterIdempotencyKeyInsert(attempt);
    }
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
    long appointmentId = appointments.saveAndFlush(a).getId();
    if (key != null) {
      // Same transaction (V3 invariant): the key is committed only together with its appointment id.
      key.complete(appointmentId);
      idempotencyKeys.flush();
    }
    return appointmentId;
  }

  /**
   * F1.8c/F1.8d: a candidate from a fresh read-only re-query (D3-1: the pre-check list is stale during a race),
   * picked by {@link CandidateOrdering#replacement} (D3-4). F1.8e: no attempt left, or nothing free -> 409
   * SLOT_TAKEN_CONCURRENTLY (OQ-6, OQ-17). Either way the conflict is logged once with its action (D5-3).
   */
  private long replaceOrGiveUp(int attempt, ResourceClash clash, Supplier<List<Long>> freeIds) {
    List<Long> free = attempt >= MAX_ATTEMPTS ? List.of() : readTx.execute(status -> freeIds.get());
    if (free.isEmpty()) {
      telemetry.logConflict(attempt, clash, ConflictAction.GAVE_UP, null);
      throw slotTakenConcurrently();
    }
    long replacement = ordering.replacement(free);
    telemetry.logConflict(attempt, clash, ConflictAction.REPLACED, replacement);
    return replacement;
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

  /** The committed appointment and the technician, bay and attempt that won (for the outcome line, D5-3). */
  private record Inserted(long appointmentId, long technicianId, long bayId, int attempts) {
  }

  /** {@code replayed}: an earlier request with the same Idempotency-Key, answered again (T6.2); attempts is 0. */
  private record Booked(AppointmentResponse response, long technicianId, long bayId, int attempts, boolean replayed) {
  }

  /** The request's Idempotency-Key and the hash of its canonical form ({@link RequestHash}, D6-4). */
  private record Idempotency(String key, String requestHash) {
  }

  /** {@code idempotency} is null without an Idempotency-Key header. */
  private record Prepared(
      long dealershipId, long serviceTypeId, long requiredSkillId, BayType requiredBayType, long vehicleId,
      long customerId, TimeSlot slot, AvailabilityResult availability, TechnicianShifts shifts,
      Idempotency idempotency) {
  }
}
