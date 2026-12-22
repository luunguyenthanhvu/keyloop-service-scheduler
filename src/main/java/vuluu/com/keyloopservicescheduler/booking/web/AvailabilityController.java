package vuluu.com.keyloopservicescheduler.booking.web;

import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vuluu.com.keyloopservicescheduler.booking.service.AvailabilityService;
import vuluu.com.keyloopservicescheduler.booking.web.dto.DayAvailabilityResponse;

/**
 * Day availability, flow F4 (OQ-7, T4.2, D4-3/D4-4). Lives in booking/web because the engine it calls is the booking
 * feature's own (SlotFinder, also used for 409 suggestions); a separate feature would depend on booking/service.
 */
@RestController
@RequestMapping("/api/v1/dealerships")
public class AvailabilityController {

  private final AvailabilityService availabilityService;

  public AvailabilityController(AvailabilityService availabilityService) {
    this.availabilityService = availabilityService;
  }

  /** F4.1-F4.2: missing or invalid parameters -> 400 INVALID_REQUEST; 404 for unknown references (D4-4). */
  @GetMapping("/{id}/availability")
  public DayAvailabilityResponse day(
      @PathVariable @Positive long id,
      @RequestParam @Positive long serviceTypeId,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
      @RequestParam(required = false) @Positive Long vehicleId) {
    return availabilityService.day(id, serviceTypeId, date, vehicleId);
  }
}
