package vuluu.com.keyloopservicescheduler.booking.service;

import java.time.ZoneId;
import java.util.List;
import vuluu.com.keyloopservicescheduler.domain.BayType;

/**
 * Everything a slot search needs that does not change from day to day (D4-3), loaded once per request by
 * {@link SchedulingDataLoader#search}. {@code vehicleId} is null for a listing without the vehicle filter.
 */
public record SlotSearch(
    long dealershipId, long serviceTypeId, Long vehicleId, ZoneId zone, int durationMinutes, long requiredSkillId,
    BayType requiredBayType, List<OpeningInterval> openingIntervals) {
}
