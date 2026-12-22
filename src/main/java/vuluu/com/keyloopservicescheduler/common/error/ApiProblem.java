package vuluu.com.keyloopservicescheduler.common.error;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import vuluu.com.keyloopservicescheduler.common.web.dto.StartTimeResponse;

/**
 * Documentation only (T5.4, D5-7): the shape of every error body that {@link ApiExceptionHandler} renders, as an
 * OpenAPI schema named {@code Problem}. Never instantiated: the handler builds Spring's {@code ProblemDetail}, which
 * only common/error may use (ArchitectureTest), so controllers reference this record in their {@code @ApiResponse}.
 * {@code OpenApiSpecIT} keeps its fields equal to the keys of a real 409 body and its allowed values equal to
 * {@link ErrorCode}. {@code type} ({@code about:blank}) and {@code instance} are left out because Spring never writes
 * them in these bodies.
 */
@Schema(name = "Problem", description = "RFC 9457 problem details with a machine-readable code (OQ-22)")
public record ApiProblem(
    @Schema(description = "Short summary of the HTTP status", example = "Conflict")
    String title,
    @Schema(description = "HTTP status code", example = "409")
    int status,
    @Schema(description = "Human-readable explanation, from the ErrorCode message template")
    String detail,
    @Schema(description = "Machine-readable error code", allowableValues = {
        "INVALID_REQUEST", "START_TIME_NOT_ON_GRID", "NOT_FOUND", "NOT_BOOKABLE", "APPOINTMENT_ALREADY_CANCELLED",
        "START_TIME_IN_PAST", "START_TIME_BEYOND_HORIZON", "OUTSIDE_OPENING_HOURS", "APPOINTMENT_ALREADY_STARTED",
        "IDEMPOTENCY_KEY_REUSED", "INTERNAL_ERROR", "SERVICE_UNAVAILABLE"})
    String code,
    @ArraySchema(arraySchema = @Schema(description = "409 NOT_BOOKABLE only: every reason that applies (OQ-6)"),
        schema = @Schema(allowableValues = {"NO_QUALIFIED_TECHNICIAN_AVAILABLE", "NO_BAY_AVAILABLE",
            "VEHICLE_ALREADY_BOOKED", "SLOT_TAKEN_CONCURRENTLY"}))
    List<String> reasons,
    @Schema(description = "409 with VEHICLE_ALREADY_BOOKED only: the overlapping appointment (OQ-20)", example = "7")
    Long conflictingAppointmentId,
    @ArraySchema(arraySchema = @Schema(
        description = "409 NOT_BOOKABLE only: up to 3 bookable starts after the requested one; [] if none (OQ-6)"))
    List<StartTimeResponse> suggestedStartTimes,
    @Schema(description = "Equals the X-Request-Id response header (OQ-24)", example = "demo-1")
    String requestId) {
}
