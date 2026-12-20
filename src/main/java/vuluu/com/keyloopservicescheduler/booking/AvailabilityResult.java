package vuluu.com.keyloopservicescheduler.booking;

import java.util.ArrayList;
import java.util.List;

/**
 * Result of the availability pre-check for one slot. Technician and bay are independent
 * resources, so each missing one is reported separately (OQ-6).
 */
public record AvailabilityResult(
    List<Long> freeTechnicianIds, List<Long> freeBayIds, List<Long> vehicleConflictIds) {

  public List<ReasonCode> reasons() {
    List<ReasonCode> reasons = new ArrayList<>();
    if (freeTechnicianIds.isEmpty()) {
      reasons.add(ReasonCode.NO_QUALIFIED_TECHNICIAN_AVAILABLE);
    }
    if (freeBayIds.isEmpty()) {
      reasons.add(ReasonCode.NO_BAY_AVAILABLE);
    }
    if (!vehicleConflictIds.isEmpty()) {
      reasons.add(ReasonCode.VEHICLE_ALREADY_BOOKED);
    }
    return reasons;
  }

  public boolean bookable() {
    return reasons().isEmpty();
  }

  public Long conflictingAppointmentId() {
    return vehicleConflictIds.isEmpty() ? null : vehicleConflictIds.getFirst();
  }
}
