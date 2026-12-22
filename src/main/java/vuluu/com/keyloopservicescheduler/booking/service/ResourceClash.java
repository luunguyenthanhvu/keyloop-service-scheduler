package vuluu.com.keyloopservicescheduler.booking.service;

/**
 * Why an insert attempt lost a race (T3.2, OQ-8, OQ-20, D3-2). TECHNICIAN, BAY and VEHICLE name the exclusion
 * constraint in V1__schema.sql that stopped the insert; DEADLOCK has no constraint name.
 */
public enum ResourceClash {

  /** {@code appointment_technician_no_overlap}: replace the technician, keep the bay (OQ-6). */
  TECHNICIAN("appointment_technician_no_overlap"),
  /** {@code appointment_bay_no_overlap}: replace the bay, keep the technician (OQ-6). */
  BAY("appointment_bay_no_overlap"),
  /** {@code appointment_vehicle_no_overlap}: never retried, 409 VEHICLE_ALREADY_BOOKED (OQ-20). */
  VEHICLE("appointment_vehicle_no_overlap"),
  /**
   * SQLSTATE 40P01 (D3-2): two uncommitted conflicting inserts waited on each other while checking an exclusion
   * constraint, and PostgreSQL aborted this one. The resource is unknown, so retry with the same technician and bay;
   * the next attempt meets the committed winner and gets a named 23P01.
   */
  DEADLOCK(null);

  private final String constraintName;

  ResourceClash(String constraintName) {
    this.constraintName = constraintName;
  }

  /** The constraint this clash stands for, or null for {@link #DEADLOCK}. */
  public String constraintName() {
    return constraintName;
  }
}
