package vuluu.com.keyloopservicescheduler.domain;

import java.time.DayOfWeek;
import java.time.LocalTime;

/** One row of {@link TechnicianShiftRepository#findShiftTimes}: a technician's weekly shift interval (OQ-11, T6.1). */
public record ShiftTime(long technicianId, DayOfWeek day, LocalTime starts, LocalTime ends) {
}
