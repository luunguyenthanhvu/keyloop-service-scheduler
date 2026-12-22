package vuluu.com.keyloopservicescheduler.booking.web;

import static vuluu.com.keyloopservicescheduler.booking.web.ApiExamples.PROBLEM_JSON;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import vuluu.com.keyloopservicescheduler.booking.service.BookingResult;
import vuluu.com.keyloopservicescheduler.booking.service.BookingService;
import vuluu.com.keyloopservicescheduler.booking.service.CancellationService;
import vuluu.com.keyloopservicescheduler.booking.web.dto.AppointmentResponse;
import vuluu.com.keyloopservicescheduler.booking.web.dto.CreateAppointmentRequest;
import vuluu.com.keyloopservicescheduler.common.error.ApiProblem;

/**
 * Booking and cancel endpoints (T2.5, OQ-16, T4.1 OQ-19). No logic here: validation by annotations, everything else
 * in BookingService and CancellationService. OpenAPI annotations document every status (T5.4); examples use the
 * demo seed ids ({@link ApiExamples}).
 */
@Tag(name = "Appointments", description = "Book, read and cancel service appointments")
@RestController
@RequestMapping("/api/v1/appointments")
@RequiredArgsConstructor
public class AppointmentController {

  private final BookingService bookingService;
  private final CancellationService cancellationService;

  /**
   * 201 + Location; 400/404/409/422 as RFC 9457 problem details (OQ-22). Optional Idempotency-Key (OQ-18, T6.2): a
   * replay is the same 201 with the same Location and {@code Idempotent-Replayed: true}.
   */
  @Operation(summary = "Book a service appointment",
      description = "Confirms the appointment only if a qualified technician and a bay of the required type are both "
          + "free for the whole duration, which the server computes (OQ-4). The system picks the technician and bay. "
          + "A technician with weekly shifts is available only inside them. "
          + "A 409 lists every reason that applies and up to three suggestedStartTimes. "
          + "With an Idempotency-Key, a repeat of a successful request returns 201 again for the same appointment.")
  @ApiResponse(responseCode = "201", description = "Booked, or (with Idempotency-Key) the replay of an earlier "
      + "successful request with the same key and body",
      headers = {
          @Header(name = "Location", description = "URL of the new appointment"),
          @Header(name = IdempotencyKeyHeader.REPLAYED, description = "Present and \"true\" only on a replay. A replay "
              + "returns the appointment as it is now (for example CANCELLED after a cancel), not a stored copy of "
              + "the first response", schema = @Schema(type = "string", allowableValues = "true"))},
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = AppointmentResponse.class),
          examples = @ExampleObject(ApiExamples.APPOINTMENT_CONFIRMED)))
  @ApiResponse(responseCode = "400", description = "Malformed request: bad JSON, missing or unknown field, no"
      + " offset, start not on the 15-minute grid, malformed Idempotency-Key",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ApiProblem.class),
          examples = @ExampleObject(ApiExamples.PROBLEM_400)))
  @ApiResponse(responseCode = "404", description = "Unknown dealership, service type or vehicle",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ApiProblem.class),
          examples = @ExampleObject(ApiExamples.PROBLEM_404_VEHICLE)))
  @ApiResponse(responseCode = "409", description = "Not bookable: every reason that applies, plus suggestedStartTimes",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ApiProblem.class),
          examples = @ExampleObject(ApiExamples.PROBLEM_409)))
  @ApiResponse(responseCode = "422", description = "Breaks a business rule: in the past, more than 90 days ahead,"
      + " outside opening hours, or Idempotency-Key already used with a different request (IDEMPOTENCY_KEY_REUSED)",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ApiProblem.class),
          examples = @ExampleObject(ApiExamples.PROBLEM_422)))
  @PostMapping
  public ResponseEntity<AppointmentResponse> create(
      @Valid @RequestBody CreateAppointmentRequest request,
      @Parameter(in = ParameterIn.HEADER, name = IdempotencyKeyHeader.NAME, required = false,
          description = "Optional (OQ-18). Same key + same request -> the original 201 again; same key + different "
              + "request -> 422 IDEMPOTENCY_KEY_REUSED. Only successful bookings are remembered, so after a 4xx the "
              + "same key can be used for the corrected request. Keys do not expire yet.",
          schema = @Schema(type = "string", pattern = IdempotencyKeyHeader.FORMAT, example = "golf-2027-01-05-0900"))
      @RequestHeader(name = IdempotencyKeyHeader.NAME, required = false) String idempotencyKey) {
    BookingResult result = bookingService.book(request, IdempotencyKeyHeader.checked(idempotencyKey));
    URI location = ServletUriComponentsBuilder.fromCurrentRequest()
        .path("/{id}").buildAndExpand(result.appointment().id()).toUri();
    ResponseEntity.BodyBuilder created = ResponseEntity.created(location);
    if (result.replayed()) {
      created.header(IdempotencyKeyHeader.REPLAYED, "true");
    }
    return created.body(result.appointment());
  }

  @Operation(summary = "Get an appointment by id")
  @ApiResponse(responseCode = "200", description = "The appointment",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = AppointmentResponse.class),
          examples = @ExampleObject(ApiExamples.APPOINTMENT_CONFIRMED)))
  @ApiResponse(responseCode = "400", description = "The id is not a number",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ApiProblem.class),
          examples = @ExampleObject(ApiExamples.PROBLEM_400_ID)))
  @ApiResponse(responseCode = "404", description = "Unknown appointment",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ApiProblem.class),
          examples = @ExampleObject(ApiExamples.PROBLEM_404_APPOINTMENT)))
  @GetMapping("/{id}")
  public AppointmentResponse get(@PathVariable long id) {
    return bookingService.get(id);
  }

  /** F3: 200 with the cancelled appointment (D4-2); 404/409/422 as problem details (OQ-19, D4-1). */
  @Operation(summary = "Cancel an appointment",
      description = "CONFIRMED -> CANCELLED; the slot becomes free. Only before the appointment starts (server clock).")
  @ApiResponse(responseCode = "200", description = "Cancelled",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = AppointmentResponse.class),
          examples = @ExampleObject(ApiExamples.APPOINTMENT_CANCELLED)))
  @ApiResponse(responseCode = "400", description = "The id is not a number",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ApiProblem.class),
          examples = @ExampleObject(ApiExamples.PROBLEM_400_ID)))
  @ApiResponse(responseCode = "404", description = "Unknown appointment",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ApiProblem.class),
          examples = @ExampleObject(ApiExamples.PROBLEM_404_APPOINTMENT)))
  @ApiResponse(responseCode = "409", description = "Already cancelled",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ApiProblem.class),
          examples = @ExampleObject(ApiExamples.PROBLEM_409_CANCELLED)))
  @ApiResponse(responseCode = "422", description = "Already started",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ApiProblem.class),
          examples = @ExampleObject(ApiExamples.PROBLEM_422_STARTED)))
  @PostMapping("/{id}/cancel")
  public AppointmentResponse cancel(@PathVariable long id) {
    return cancellationService.cancel(id);
  }
}
