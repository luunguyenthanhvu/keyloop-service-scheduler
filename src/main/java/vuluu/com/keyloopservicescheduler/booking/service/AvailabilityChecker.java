package vuluu.com.keyloopservicescheduler.booking.service;

import org.springframework.stereotype.Component;
import vuluu.com.keyloopservicescheduler.domain.AppointmentRepository;
import vuluu.com.keyloopservicescheduler.domain.ServiceBayRepository;
import vuluu.com.keyloopservicescheduler.domain.ServiceType;
import vuluu.com.keyloopservicescheduler.domain.TechnicianRepository;

/**
 * Availability pre-check (T2.3, REQ-2.1..2.7). Reads committed CONFIRMED appointments at request time (REQ-2.7) with
 * the JPQL overlap {@code startAt < :end AND endAt > :start}, the same half-open rule as the exclusion constraints
 * (P-2, OQ-2). It is only a pre-check: the constraints decide at insert time (REQ-2.8, Phase 3).
 */
@Component
public class AvailabilityChecker {

  private final TechnicianRepository technicians;
  private final ServiceBayRepository bays;
  private final AppointmentRepository appointments;

  public AvailabilityChecker(
      TechnicianRepository technicians, ServiceBayRepository bays, AppointmentRepository appointments) {
    this.technicians = technicians;
    this.bays = bays;
    this.appointments = appointments;
  }

  /** BR-7 qualified technician (OQ-9, OQ-11), BR-8 bay of the required type (OQ-10), BR-9 vehicle (OQ-20). */
  public AvailabilityResult check(long dealershipId, ServiceType serviceType, long vehicleId, TimeSlot slot) {
    return new AvailabilityResult(
        technicians.findFreeQualifiedIds(
            dealershipId, serviceType.getRequiredSkill().getId(), slot.startAt(), slot.endAt()),
        bays.findFreeIds(dealershipId, serviceType.getRequiredBayType(), slot.startAt(), slot.endAt()),
        appointments.findOverlappingIdsForVehicle(vehicleId, slot.startAt(), slot.endAt()));
  }
}
