package vuluu.com.keyloopservicescheduler.booking;

import java.time.OffsetDateTime;

/** Input of a booking. There is deliberately no end time or duration (OQ-4). */
public record BookingCommand(long dealershipId, long vehicleId, long serviceTypeId, OffsetDateTime startTime) {
}
