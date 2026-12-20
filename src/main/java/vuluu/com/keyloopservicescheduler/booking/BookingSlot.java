package vuluu.com.keyloopservicescheduler.booking;

import java.time.Instant;
import java.time.ZoneId;

/** A validated half-open booking interval [startAt, endAt) (OQ-2) and the dealership zone. */
public record BookingSlot(Instant startAt, Instant endAt, ZoneId zone) {
}
