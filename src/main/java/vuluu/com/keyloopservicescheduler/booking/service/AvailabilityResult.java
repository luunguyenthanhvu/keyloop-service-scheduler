package vuluu.com.keyloopservicescheduler.booking.service;

import java.util.ArrayList;
import java.util.List;
import vuluu.com.keyloopservicescheduler.common.error.ErrorCode;

/** Outcome of the pre-check: free candidates by id, and overlapping appointments of the vehicle. */
public record AvailabilityResult(List<Long> freeTechnicianIds, List<Long> freeBayIds, List<Long> vehicleConflictIds) {

  /** Every reason that applies, in a fixed order, no priority between them (OQ-6). */
  public List<ErrorCode> reasons() {
    List<ErrorCode> reasons = new ArrayList<>();
    if (freeTechnicianIds.isEmpty()) {
      reasons.add(ErrorCode.NO_QUALIFIED_TECHNICIAN_AVAILABLE);
    }
    if (freeBayIds.isEmpty()) {
      reasons.add(ErrorCode.NO_BAY_AVAILABLE);
    }
    if (!vehicleConflictIds.isEmpty()) {
      reasons.add(ErrorCode.VEHICLE_ALREADY_BOOKED);
    }
    return reasons;
  }

  public boolean bookable() {
    return reasons().isEmpty();
  }

  /** The oldest overlapping appointment of the vehicle, or null (OQ-20). */
  public Long conflictingAppointmentId() {
    return vehicleConflictIds.isEmpty() ? null : vehicleConflictIds.getFirst();
  }
}
