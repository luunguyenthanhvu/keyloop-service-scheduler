package vuluu.com.keyloopservicescheduler.common.error;

/** What a {@link ErrorCode#NOT_FOUND} refers to (REQ-1.3, OQ-16); its label is used in the message. */
public enum Resource {
  DEALERSHIP("Dealership"),
  SERVICE_TYPE("Service type"),
  VEHICLE("Vehicle"),
  APPOINTMENT("Appointment");

  private final String label;

  Resource(String label) {
    this.label = label;
  }

  @Override
  public String toString() {
    return label;
  }
}
