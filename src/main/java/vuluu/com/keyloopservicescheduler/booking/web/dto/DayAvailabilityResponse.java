package vuluu.com.keyloopservicescheduler.booking.web.dto;

import java.time.LocalDate;
import java.util.List;
import vuluu.com.keyloopservicescheduler.common.web.dto.StartTimeResponse;

/**
 * Every bookable start of one dealership-local day (OQ-7, T4.2, D4-4). {@code durationMinutes} is the resolved
 * duration (the dealership override applies, OQ-4). {@code vehicleId} is null when the listing was not filtered by
 * vehicle. Not a reservation: a listed start can be taken before it is booked.
 */
public record DayAvailabilityResponse(
    long dealershipId,
    long serviceTypeId,
    Long vehicleId,
    LocalDate date,
    String timeZone,
    int durationMinutes,
    List<StartTimeResponse> startTimes) {
}
