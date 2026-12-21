package vuluu.com.keyloopservicescheduler.domain;

/** Appointment lifecycle (OQ-16, OQ-19). Only CONFIRMED rows block resources (OQ-17). */
public enum AppointmentStatus {
  CONFIRMED,
  CANCELLED
}
