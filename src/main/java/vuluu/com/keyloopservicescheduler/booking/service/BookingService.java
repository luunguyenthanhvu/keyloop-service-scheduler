package vuluu.com.keyloopservicescheduler.booking.service;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import vuluu.com.keyloopservicescheduler.booking.web.dto.AppointmentResponse;
import vuluu.com.keyloopservicescheduler.booking.web.dto.CreateAppointmentRequest;
import vuluu.com.keyloopservicescheduler.common.error.BusinessException;
import vuluu.com.keyloopservicescheduler.common.error.Resource;
import vuluu.com.keyloopservicescheduler.domain.Appointment;
import vuluu.com.keyloopservicescheduler.domain.AppointmentRepository;
import vuluu.com.keyloopservicescheduler.domain.AppointmentStatus;
import vuluu.com.keyloopservicescheduler.domain.CustomerRepository;
import vuluu.com.keyloopservicescheduler.domain.Dealership;
import vuluu.com.keyloopservicescheduler.domain.DealershipOpeningHoursRepository;
import vuluu.com.keyloopservicescheduler.domain.DealershipRepository;
import vuluu.com.keyloopservicescheduler.domain.DealershipServiceDuration;
import vuluu.com.keyloopservicescheduler.domain.DealershipServiceDurationId;
import vuluu.com.keyloopservicescheduler.domain.DealershipServiceDurationRepository;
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
 *   <li>F1.7-F1.8, own READ COMMITTED transaction: lowest-id technician and bay (OQ-8), insert and flush.</li>
 * </ol>
 *
 * <p>Phase 2 makes one insert attempt. A concurrent booking that wins between pre-check and insert is still stopped
 * by the exclusion constraints (REQ-2.8), but surfaces as 500 until Phase 3 maps SQLSTATE 23P01 and retries (T3.1-3.3).
 * Not {@code @Transactional} on purpose: Phase 3 needs one transaction per attempt (OQ-17).
 */
@Service
public class BookingService {

  private final DealershipRepository dealerships;
  private final ServiceTypeRepository serviceTypes;
  private final VehicleRepository vehicles;
  private final CustomerRepository customers;
  private final TechnicianRepository technicians;
  private final ServiceBayRepository bays;
  private final AppointmentRepository appointments;
  private final DealershipOpeningHoursRepository openingHours;
  private final DealershipServiceDurationRepository durationOverrides;
  private final BookingRules rules;
  private final AvailabilityChecker availability;
  private final CandidateOrdering ordering;
  private final AppointmentMapper mapper;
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
      DealershipOpeningHoursRepository openingHours,
      DealershipServiceDurationRepository durationOverrides,
      BookingRules rules,
      AvailabilityChecker availability,
      CandidateOrdering ordering,
      AppointmentMapper mapper,
      PlatformTransactionManager transactionManager) {
    this.dealerships = dealerships;
    this.serviceTypes = serviceTypes;
    this.vehicles = vehicles;
    this.customers = customers;
    this.technicians = technicians;
    this.bays = bays;
    this.appointments = appointments;
    this.openingHours = openingHours;
    this.durationOverrides = durationOverrides;
    this.rules = rules;
    this.availability = availability;
    this.ordering = ordering;
    this.mapper = mapper;
    this.readTx = new TransactionTemplate(transactionManager);
    this.readTx.setReadOnly(true);
    this.writeTx = new TransactionTemplate(transactionManager);
    this.writeTx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
  }

  /** Books an appointment or throws {@link BusinessException}. */
  public AppointmentResponse book(CreateAppointmentRequest request) {
    Prepared prepared = readTx.execute(status -> prepare(request));
    AvailabilityResult pre = prepared.availability();
    if (!pre.bookable()) {
      throw BusinessException.notBookable(pre.reasons(), pre.conflictingAppointmentId());
    }
    long technicianId = ordering.technicians(pre.freeTechnicianIds()).getFirst();
    long bayId = ordering.bays(pre.freeBayIds()).getFirst();
    long id = writeTx.execute(status -> insert(prepared, technicianId, bayId));
    return get(id);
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
    Integer override = durationOverrides
        .findById(new DealershipServiceDurationId(dealership.getId(), serviceType.getId()))
        .map(DealershipServiceDuration::getDurationMinutes)
        .orElse(null);
    TimeSlot slot = BookingRules.slot(request.startTime(), dealership.zoneId(),
        BookingRules.durationMinutes(serviceType.getDefaultDurationMinutes(), override));

    // BR-3, BR-5, BR-6.
    List<OpeningInterval> intervals = openingHours.findByDealershipId(dealership.getId()).stream()
        .map(h -> new OpeningInterval(h.getDayOfWeek(), h.getOpens(), h.getCloses()))
        .toList();
    rules.validate(slot, intervals);

    // BR-7, BR-8, BR-9. G3: any vehicle may be booked at any dealership.
    AvailabilityResult result = availability.check(dealership.getId(), serviceType, vehicle.getId(), slot);
    // BR-11 (OQ-14): the customer is the vehicle's owner now; the id is snapshotted on the appointment.
    return new Prepared(dealership.getId(), serviceType.getId(), vehicle.getId(), vehicle.getOwner().getId(),
        slot, result);
  }

  private long insert(Prepared p, long technicianId, long bayId) {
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
    // Flush so a constraint violation surfaces inside this transaction (Phase 3 catches it here).
    return appointments.saveAndFlush(a).getId();
  }

  private record Prepared(
      long dealershipId, long serviceTypeId, long vehicleId, long customerId,
      TimeSlot slot, AvailabilityResult availability) {
  }
}
