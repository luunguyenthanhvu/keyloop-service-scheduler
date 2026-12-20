package vuluu.com.keyloopservicescheduler.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;

/**
 * Booking request (REQ-1.1). There is no end time or duration field: the end is computed from the
 * service type (OQ-4). Unknown JSON fields are rejected with 400 (spring.jackson fail-on-unknown).
 */
public record CreateAppointmentRequest(
    @NotNull @Schema(example = "1") Long dealershipId,
    @NotNull @Schema(example = "1") Long vehicleId,
    @NotNull @Schema(example = "1") Long serviceTypeId,
    @NotNull
    @Schema(description = "Desired start, ISO-8601 with offset, on a 15-minute boundary in the dealership's local time",
        example = "2027-01-04T09:00:00+07:00")
    OffsetDateTime startTime) {
}
