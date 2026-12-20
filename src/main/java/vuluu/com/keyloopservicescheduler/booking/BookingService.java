package vuluu.com.keyloopservicescheduler.booking;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import vuluu.com.keyloopservicescheduler.booking.ExclusionViolations.Resource;
import vuluu.com.keyloopservicescheduler.domain.Appointment;
import vuluu.com.keyloopservicescheduler.domain.AppointmentRepository;
import vuluu.com.keyloopservicescheduler.domain.CustomerRepository;
import vuluu.com.keyloopservicescheduler.domain.Dealership;
import vuluu.com.keyloopservicescheduler.domain.DealershipRepository;
import vuluu.com.keyloopservicescheduler.domain.ServiceBayRepository;
import vuluu.com.keyloopservicescheduler.domain.ServiceType;
import vuluu.com.keyloopservicescheduler.domain.ServiceTypeRepository;
import vuluu.com.keyloopservicescheduler.domain.TechnicianRepository;
import vuluu.com.keyloopservicescheduler.domain.Vehicle;
import vuluu.com.keyloopservicescheduler.domain.VehicleRepository;
import vuluu.com.keyloopservicescheduler.observability.BookingMetrics;

/**
 * Booking flow (REQ-1..REQ-3, OQ-16, OQ-17).
 *
 * <ol>
 *   <li>Read transaction: load references (404), validate rules (400/422), pre-check availability.
 *       Refuse with 409 and every applicable reason if the slot is not bookable.</li>
 *   <li>Insert attempts, each in its OWN read-committed transaction. PostgreSQL aborts a whole
 *       transaction after any failed statement, so retrying inside one transaction cannot work.</li>
 *   <li>If an insert hits an exclusion constraint (SQLSTATE 23P01), the constraint name says which
 *       resource clashed; only that one is replaced with the next candidate (OQ-8). A vehicle
 *       clash is not retried (VEHICLE_ALREADY_BOOKED). At most {@link #MAX_ATTEMPTS} attempts,
 *       then SLOT_TAKEN_CONCURRENTLY.</li>
 * </ol>
 *
 * This class is intentionally not @Transactional.
 */
@Service
public class BookingService {

  /** Insert attempts per booking (OQ-17). */
  public static final int MAX_ATTEMPTS = 3;

  private static final Logger log = LoggerFactory.getLogger(BookingService.class);

  private final DealershipRepository dealerships;
  private final ServiceTypeRepository serviceTypes;
  private final VehicleRepository vehicles;
  private final CustomerRepository customers;
  private final TechnicianRepository technicians;
  private final ServiceBayRepository bays;
  private final AppointmentRepository appointments;
  private final BookingRules rules;
  private final AvailabilityChecker availability;
  private final CandidateOrdering ordering;
  private final BookingMetrics metrics;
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
      BookingRules rules,
      AvailabilityChecker availability,
      CandidateOrdering ordering,
      BookingMetrics metrics,
      BookingAttemptListener attemptListener,
      PlatformTransactionManager transactionManager) {
    this.dealerships = dealerships;
    this.serviceTypes = serviceTypes;
    this.vehicles = vehicles;
    this.customers = customers;
    this.technicians = technicians;
    this.bays = bays;
    this.appointments = appointments;
    this.rules = rules;
    this.availability = availability;
    this.ordering = ordering;
    this.metrics = metrics;
    this.attemptListener = attemptListener;
    this.readTx = new TransactionTemplate(transactionManager);
    this.readTx.setReadOnly(true);
    this.writeTx = new TransactionTemplate(transactionManager);
    this.writeTx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
  }

  /** Books an appointment or throws {@link BookingException}. */
  public AppointmentDetails book(BookingCommand command) {
    return metrics.timeBooking(() -> {
      try {
        AppointmentDetails booked = doBook(command);
        metrics.outcome("confirmed", "none");
        return booked;
      } catch (BookingException e) {
        String reason = e.reasons().isEmpty() ? e.code().name() : e.reasons().getFirst().name();
        metrics.outcome(e.code() == ErrorCode.NOT_BOOKABLE ? "rejected" : "invalid", reason);
        log.info("Booking refused: code={} reasons={} dealershipId={} vehicleId={} serviceTypeId={} start={}",
            e.code(), e.reasons(), command.dealershipId(), command.vehicleId(),
            command.serviceTypeId(), command.startTime());
        throw e;
      }
    });
  }

  private AppointmentDetails doBook(BookingCommand command) {
    Prepared prepared = readTx.execute(status -> prepare(command));
    AvailabilityResult pre = prepared.availability();
    if (!pre.bookable()) {
      throw BookingException.notBookable(pre.reasons(), pre.conflictingAppointmentId());
    }

    List<Long> techCandidates = ordering.technicians(pre.freeTechnicianIds(), prepared.slot());
    List<Long> bayCandidates = ordering.bays(pre.freeBayIds(), prepared.slot());
    int t = 0;
    int b = 0;
    for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
      if (t >= techCandidates.size() || b >= bayCandidates.size()) {
        break;
      }
      long technicianId = techCandidates.get(t);
      long bayId = bayCandidates.get(b);
      attemptListener.beforeInsert(attempt, technicianId, bayId);
      try {
        long id = writeTx.execute(status -> insert(prepared, technicianId, bayId));
        log.info("Appointment confirmed: id={} technicianId={} bayId={} attempt={}",
            id, technicianId, bayId, attempt);
        return get(id);
      } catch (RuntimeException e) {
        Resource clashed = ExclusionViolations.clashingResource(e).orElseThrow(() -> e);
        metrics.retry(clashed.name());
        log.info("Insert attempt {} lost a race on {} (technicianId={}, bayId={})",
            attempt, clashed, technicianId, bayId);
        switch (clashed) {
          case TECHNICIAN -> t++;
          case BAY -> b++;
          case VEHICLE -> throw BookingException.notBookable(
              List.of(ReasonCode.VEHICLE_ALREADY_BOOKED), findVehicleConflict(prepared).orElse(null));
        }
      }
    }
    throw BookingException.notBookable(List.of(ReasonCode.SLOT_TAKEN_CONCURRENTLY), null);
  }

  private Prepared prepare(BookingCommand command) {
    Dealership dealership = dealerships.findById(command.dealershipId())
        .orElseThrow(() -> BookingException.notFound("Dealership", command.dealershipId()));
    ServiceType serviceType = serviceTypes.findById(command.serviceTypeId())
        .orElseThrow(() -> BookingException.notFound("Service type", command.serviceTypeId()));
    Vehicle vehicle = vehicles.findById(command.vehicleId())
        .orElseThrow(() -> BookingException.notFound("Vehicle", command.vehicleId()));
    BookingSlot slot = rules.validateNewBooking(
        dealership.zoneId(), command.startTime(), serviceType.getDurationMinutes());
    AvailabilityResult result = availability.check(dealership.getId(), serviceType, vehicle.getId(), slot);
    return new Prepared(
        dealership.getId(), serviceType.getId(), vehicle.getId(), vehicle.getOwner().getId(), slot, result);
  }

  private long insert(Prepared p, long technicianId, long bayId) {
    Appointment appointment = Appointment.confirmed(
        dealerships.getReferenceById(p.dealershipId()),
        customers.getReferenceById(p.customerId()),
        vehicles.getReferenceById(p.vehicleId()),
        serviceTypes.getReferenceById(p.serviceTypeId()),
        technicians.getReferenceById(technicianId),
        bays.getReferenceById(bayId),
        p.slot().startAt(),
        p.slot().endAt(),
        rules.now());
    // Flush now so a constraint violation surfaces inside this attempt's transaction.
    return appointments.saveAndFlush(appointment).getId();
  }

  private Optional<Long> findVehicleConflict(Prepared p) {
    return Optional.ofNullable(readTx.execute(status -> appointments
        .findOverlappingIdsForVehicle(p.vehicleId(), p.slot().startAt(), p.slot().endAt())
        .stream().findFirst().orElse(null)));
  }

  /** Single-slot availability check (OQ-7 NICE-1). Same validation and same check as booking. */
  public AvailabilityDetails checkAvailability(
      long dealershipId, long serviceTypeId, Long vehicleId, OffsetDateTime startTime) {
    return readTx.execute(status -> {
      Dealership dealership = dealerships.findById(dealershipId)
          .orElseThrow(() -> BookingException.notFound("Dealership", dealershipId));
      ServiceType serviceType = serviceTypes.findById(serviceTypeId)
          .orElseThrow(() -> BookingException.notFound("Service type", serviceTypeId));
      if (vehicleId != null && !vehicles.existsById(vehicleId)) {
        throw BookingException.notFound("Vehicle", vehicleId);
      }
      BookingSlot slot = rules.validateNewBooking(
          dealership.zoneId(), startTime, serviceType.getDurationMinutes());
      AvailabilityResult r = availability.check(dealershipId, serviceType, vehicleId, slot);
      return new AvailabilityDetails(
          r.bookable(),
          r.reasons(),
          slot.startAt(),
          slot.endAt(),
          LocalDateTime.ofInstant(slot.startAt(), slot.zone()),
          LocalDateTime.ofInstant(slot.endAt(), slot.zone()),
          slot.zone().getId(),
          r.freeTechnicianIds().size(),
          r.freeBayIds().size(),
          r.conflictingAppointmentId());
    });
  }

  public AppointmentDetails get(long appointmentId) {
    return readTx.execute(status -> appointments.findDetailedById(appointmentId)
        .map(AppointmentDetails::from)
        .orElseThrow(() -> BookingException.notFound("Appointment", appointmentId)));
  }

  /**
   * Cancels a CONFIRMED appointment that has not started (OQ-19). The partial exclusion
   * constraints only cover CONFIRMED rows, so the slot is free again immediately.
   */
  public AppointmentDetails cancel(long appointmentId) {
    long id = writeTx.execute(status -> {
      Appointment a = appointments.findById(appointmentId)
          .orElseThrow(() -> BookingException.notFound("Appointment", appointmentId));
      if (a.isCancelled()) {
        throw new BookingException(
            ErrorCode.APPOINTMENT_ALREADY_CANCELLED, "Appointment " + appointmentId + " is already cancelled");
      }
      rules.checkCancellable(a.getStartAt());
      a.cancel(rules.now());
      return a.getId();
    });
    log.info("Appointment cancelled: id={}", id);
    return get(id);
  }

  private record Prepared(
      long dealershipId,
      long serviceTypeId,
      long vehicleId,
      long customerId,
      BookingSlot slot,
      AvailabilityResult availability) {
  }
}
