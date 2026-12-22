package vuluu.com.keyloopservicescheduler.booking.web;

import static vuluu.com.keyloopservicescheduler.booking.web.ApiExamples.PROBLEM_JSON;

import io.swagger.v3.oas.annotations.Operation;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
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

  /** 201 + Location; 400/404/409/422 as RFC 9457 problem details (OQ-22). */
  @Operation(summary = "Book a service appointment",
      description = "Confirms the appointment only if a qualified technician and a bay of the required type are both "
          + "free for the whole duration, which the server computes (OQ-4). The system picks the technician and bay. "
          + "A 409 lists every reason that applies and up to three suggestedStartTimes.")
  @ApiResponse(responseCode = "201", description = "Booked",
      headers = @Header(name = "Location", description = "URL of the new appointment"),
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = AppointmentResponse.class),
          examples = @ExampleObject(ApiExamples.APPOINTMENT_CONFIRMED)))
  @ApiResponse(responseCode = "400", description = "Malformed request: bad JSON, missing or unknown field, no"
      + " offset, start not on the 15-minute grid",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ApiProblem.class),
          examples = @ExampleObject(ApiExamples.PROBLEM_400)))
  @ApiResponse(responseCode = "404", description = "Unknown dealership, service type or vehicle",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ApiProblem.class),
          examples = @ExampleObject(ApiExamples.PROBLEM_404_VEHICLE)))
  @ApiResponse(responseCode = "409", description = "Not bookable: every reason that applies, plus suggestedStartTimes",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ApiProblem.class),
          examples = @ExampleObject(ApiExamples.PROBLEM_409)))
  @ApiResponse(responseCode = "422", description = "Breaks a business rule: in the past, more than 90 days ahead,"
      + " or outside opening hours",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ApiProblem.class),
          examples = @ExampleObject(ApiExamples.PROBLEM_422)))
  @PostMapping
  public ResponseEntity<AppointmentResponse> create(@Valid @RequestBody CreateAppointmentRequest request) {
    AppointmentResponse created = bookingService.book(request);
    URI location = ServletUriComponentsBuilder.fromCurrentRequest()
        .path("/{id}").buildAndExpand(created.id()).toUri();
    return ResponseEntity.created(location).body(created);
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
