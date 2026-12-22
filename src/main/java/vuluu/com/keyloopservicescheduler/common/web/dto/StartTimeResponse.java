package vuluu.com.keyloopservicescheduler.common.web.dto;

import java.time.Instant;
import java.time.OffsetDateTime;

/**
 * Shared response DTO (Phase 4 review): used by the day listing ({@code DayAvailabilityResponse}) and by the 409
 * NOT_BOOKABLE body ({@code suggestedStartTimes}), so both, and later a UI, read one contract. Lives in common so
 * that common/error can type the 409 without depending on a feature.
 *
 * <p>One bookable start (OQ-7 listing, OQ-6 suggestions): UTC instants and dealership-local times WITH the offset in
 * force at that instant (OQ-1, D4-7), so the two 01:30 starts of a DST fall-back day stay distinct.
 */
public record StartTimeResponse(
    Instant startTime,
    Instant endTime,
    OffsetDateTime localStartTime,
    OffsetDateTime localEndTime) {
}
