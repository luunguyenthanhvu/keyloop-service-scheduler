package vuluu.com.keyloopservicescheduler.booking;

import java.util.List;
import org.springframework.stereotype.Component;
import vuluu.com.keyloopservicescheduler.domain.AppointmentRepository;
import vuluu.com.keyloopservicescheduler.domain.ServiceBayRepository;
import vuluu.com.keyloopservicescheduler.domain.ServiceType;
import vuluu.com.keyloopservicescheduler.domain.TechnicianRepository;

/**
 * The single availability check used by both the booking path and the availability endpoint,
 * so the two cannot disagree (OQ-7). It reads committed appointments at request time (REQ-2.7).
 * It is a pre-check only: the exclusion constraints decide at insert time (REQ-2.8).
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

  /** @param vehicleId may be null, in which case the vehicle is not checked */
  public AvailabilityResult check(long dealershipId, ServiceType serviceType, Long vehicleId, BookingSlot slot) {
    List<Long> freeTechnicians = technicians.findFreeQualifiedIds(
        dealershipId, serviceType.getRequiredSkill().getId(), slot.startAt(), slot.endAt());
    List<Long> freeBays = bays.findFreeIds(
        dealershipId, serviceType.getRequiredBayType().name(), slot.startAt(), slot.endAt());
    List<Long> vehicleConflicts = vehicleId == null
        ? List.of()
        : appointments.findOverlappingIdsForVehicle(vehicleId, slot.startAt(), slot.endAt());
    return new AvailabilityResult(freeTechnicians, freeBays, vehicleConflicts);
  }
}
