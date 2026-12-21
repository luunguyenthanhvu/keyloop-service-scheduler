package vuluu.com.keyloopservicescheduler.booking.web;

import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import vuluu.com.keyloopservicescheduler.booking.service.BookingService;
import vuluu.com.keyloopservicescheduler.booking.web.dto.AppointmentResponse;
import vuluu.com.keyloopservicescheduler.booking.web.dto.CreateAppointmentRequest;

/** Booking endpoints (T2.5, OQ-16). No logic here: validation by annotations, everything else in BookingService. */
@RestController
@RequestMapping("/api/v1/appointments")
public class AppointmentController {

  private final BookingService bookingService;

  public AppointmentController(BookingService bookingService) {
    this.bookingService = bookingService;
  }

  /** 201 + Location; 400/404/409/422 as RFC 9457 problem details (OQ-22). */
  @PostMapping
  public ResponseEntity<AppointmentResponse> create(@Valid @RequestBody CreateAppointmentRequest request) {
    AppointmentResponse created = bookingService.book(request);
    URI location = ServletUriComponentsBuilder.fromCurrentRequest()
        .path("/{id}").buildAndExpand(created.id()).toUri();
    return ResponseEntity.created(location).body(created);
  }

  @GetMapping("/{id}")
  public AppointmentResponse get(@PathVariable long id) {
    return bookingService.get(id);
  }
}
