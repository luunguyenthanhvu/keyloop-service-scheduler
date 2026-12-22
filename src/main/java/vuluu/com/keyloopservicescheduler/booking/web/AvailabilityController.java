package vuluu.com.keyloopservicescheduler.booking.web;

import static vuluu.com.keyloopservicescheduler.booking.web.ApiExamples.PROBLEM_JSON;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vuluu.com.keyloopservicescheduler.booking.service.AvailabilityService;
import vuluu.com.keyloopservicescheduler.booking.web.dto.DayAvailabilityResponse;
import vuluu.com.keyloopservicescheduler.common.error.ApiProblem;

/**
 * Day availability, flow F4 (OQ-7, T4.2, D4-3/D4-4). Lives in booking/web because the engine it calls is the booking
 * feature's own (SlotFinder, also used for 409 suggestions); a separate feature would depend on booking/service.
 */
@Tag(name = "Availability", description = "Bookable start times of one dealership-local day")
@RestController
@RequestMapping("/api/v1/dealerships")
@RequiredArgsConstructor
public class AvailabilityController {

  private final AvailabilityService availabilityService;

  /** F4.1-F4.2: missing or invalid parameters -> 400 INVALID_REQUEST; 404 for unknown references (D4-4). */
  @Operation(summary = "List the bookable start times of one day",
      description = "Every start on the 15-minute grid of the dealership-local day that can be booked now: a "
          + "qualified technician and a bay of the required type are free for the whole duration. A past day, a day "
          + "beyond 90 days or a closed day gives an empty list. Not a reservation.")
  @ApiResponse(responseCode = "200", description = "The bookable starts",
      content = @Content(mediaType = "application/json",
          schema = @Schema(implementation = DayAvailabilityResponse.class),
          examples = @ExampleObject(ApiExamples.DAY_AVAILABILITY)))
  @ApiResponse(responseCode = "400", description = "Missing or invalid parameter",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ApiProblem.class),
          examples = @ExampleObject(ApiExamples.PROBLEM_400_PARAM)))
  @ApiResponse(responseCode = "404", description = "Unknown dealership, service type or vehicle",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ApiProblem.class),
          examples = @ExampleObject(ApiExamples.PROBLEM_404_DEALERSHIP)))
  @GetMapping("/{id}/availability")
  public DayAvailabilityResponse day(
      @PathVariable @Positive long id,
      @RequestParam @Positive long serviceTypeId,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
      @RequestParam(required = false) @Positive Long vehicleId) {
    return availabilityService.day(id, serviceTypeId, date, vehicleId);
  }
}
