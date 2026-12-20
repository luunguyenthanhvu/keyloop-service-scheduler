package vuluu.com.keyloopservicescheduler.domain;

/** Appointment lifecycle (OQ-16, OQ-19). Only CONFIRMED appointments occupy resources. */
public enum AppointmentStatus {
  CONFIRMED,
  CANCELLED
}
