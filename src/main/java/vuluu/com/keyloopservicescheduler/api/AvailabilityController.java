package vuluu.com.keyloopservicescheduler.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.OffsetDateTime;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vuluu.com.keyloopservicescheduler.booking.AvailabilityDetails;
import vuluu.com.keyloopservicescheduler.booking.BookingService;

@RestController
@RequestMapping("/api/v1/availability")
@Tag(name = "Availability")
public class AvailabilityController {

  private final BookingService bookingService;

  public AvailabilityController(BookingService bookingService) {
    this.bookingService = bookingService;
  }

  @GetMapping
  @Operation(summary = "Check whether one start time is bookable",
      description = "Runs the same validation and availability check as booking, without booking. "
          + "The result is not a reservation: the slot can be taken before you book.")
  public AvailabilityDetails check(
      @RequestParam long dealershipId,
      @RequestParam long serviceTypeId,
      @RequestParam(required = false) Long vehicleId,
      @Parameter(description = "ISO-8601 with offset; URL-encode '+' as %2B", example = "2027-01-04T09:00:00Z")
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime startTime) {
    return bookingService.checkAvailability(dealershipId, serviceTypeId, vehicleId, startTime);
  }
}
