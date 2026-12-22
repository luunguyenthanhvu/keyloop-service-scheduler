package vuluu.com.keyloopservicescheduler.booking.web.dto;

import java.time.Instant;
import java.time.OffsetDateTime;

/**
 * One bookable start (OQ-7 listing, OQ-6 suggestions): UTC instants and dealership-local times WITH the offset in
 * force at that instant (OQ-1, D4-7), so the two 01:30 starts of a DST fall-back day stay distinct.
 */
public record StartTimeResponse(
    Instant startTime,
    Instant endTime,
    OffsetDateTime localStartTime,
    OffsetDateTime localEndTime) {
}
