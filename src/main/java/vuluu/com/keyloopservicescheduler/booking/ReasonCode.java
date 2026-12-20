package vuluu.com.keyloopservicescheduler.booking;

/**
 * Why a booking was refused with 409 (OQ-6, OQ-20). All reasons that apply are reported, in this
 * declaration order, with no priority between them.
 */
public enum ReasonCode {
  NO_QUALIFIED_TECHNICIAN_AVAILABLE,
  NO_BAY_AVAILABLE,
  VEHICLE_ALREADY_BOOKED,
  /** The pre-check found free candidates but concurrent bookings took them before our insert. */
  SLOT_TAKEN_CONCURRENTLY
}
