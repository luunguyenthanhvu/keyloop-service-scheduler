package vuluu.com.keyloopservicescheduler.booking.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.OffsetDateTime;

/**
 * Booking request (REQ-1.1, BR-1). No end time or duration field: the server computes the end (OQ-4). The customer is
 * the vehicle's owner (OQ-14). Unknown fields (e.g. {@code endTime}) -> 400 (spring.jackson fail-on-unknown).
 */
public record CreateAppointmentRequest(
    @NotNull @Positive @Schema(example = "1") Long vehicleId,
    @NotNull @Positive @Schema(example = "1") Long serviceTypeId,
    @NotNull @Positive @Schema(example = "1") Long dealershipId,
    @NotNull
    @Schema(description = "Desired start, ISO-8601 with offset, on a 15-minute boundary in the dealership's local time",
        example = "2027-01-05T09:00:00Z")
    OffsetDateTime startTime) {
}
