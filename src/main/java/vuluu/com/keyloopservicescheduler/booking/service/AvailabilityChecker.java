package vuluu.com.keyloopservicescheduler.booking.service;

import java.util.List;
import org.springframework.stereotype.Component;
import vuluu.com.keyloopservicescheduler.domain.AppointmentRepository;
import vuluu.com.keyloopservicescheduler.domain.BayType;
import vuluu.com.keyloopservicescheduler.domain.ServiceBayRepository;
import vuluu.com.keyloopservicescheduler.domain.ServiceType;
import vuluu.com.keyloopservicescheduler.domain.TechnicianRepository;

/**
 * Availability pre-check (T2.3, REQ-2.1..2.7). Reads committed CONFIRMED appointments at request time (REQ-2.7) with
 * the JPQL overlap {@code startAt < :end AND endAt > :start}, the same half-open rule as the exclusion constraints
 * (P-2, OQ-2). It is only a pre-check: the constraints decide at insert time (REQ-2.8); after a
 * clash BookingService calls the single-resource queries again in a fresh transaction (D3-1, Phase 3).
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
        freeTechnicianIds(dealershipId, serviceType.getRequiredSkill().getId(), slot),
        freeBayIds(dealershipId, serviceType.getRequiredBayType(), slot),
        vehicleConflictIds(vehicleId, slot));
  }

  /** Free qualified technicians; also the fresh re-query after a technician clash (D3-1, T3.3). */
  public List<Long> freeTechnicianIds(long dealershipId, long requiredSkillId, TimeSlot slot) {
    return technicians.findFreeQualifiedIds(dealershipId, requiredSkillId, slot.startAt(), slot.endAt());
  }

  /** Free bays of the required type; also the fresh re-query after a bay clash (D3-1, T3.3). */
  public List<Long> freeBayIds(long dealershipId, BayType requiredBayType, TimeSlot slot) {
    return bays.findFreeIds(dealershipId, requiredBayType, slot.startAt(), slot.endAt());
  }

  /** Overlapping CONFIRMED appointments of the vehicle, oldest first; also read after a vehicle clash (OQ-20). */
  public List<Long> vehicleConflictIds(long vehicleId, TimeSlot slot) {
    return appointments.findOverlappingIdsForVehicle(vehicleId, slot.startAt(), slot.endAt());
  }
}
