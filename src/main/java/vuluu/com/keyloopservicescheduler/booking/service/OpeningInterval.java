package vuluu.com.keyloopservicescheduler.booking.service;

import java.time.DayOfWeek;
import java.time.LocalTime;

/** One weekly opening interval in dealership-local time (OQ-3). Kept apart from the entity so the rules stay pure. */
public record OpeningInterval(DayOfWeek day, LocalTime opens, LocalTime closes) {
}
