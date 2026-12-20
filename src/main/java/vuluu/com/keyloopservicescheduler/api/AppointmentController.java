package vuluu.com.keyloopservicescheduler.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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
import vuluu.com.keyloopservicescheduler.booking.AppointmentDetails;
import vuluu.com.keyloopservicescheduler.booking.BookingCommand;
import vuluu.com.keyloopservicescheduler.booking.BookingService;

@RestController
@RequestMapping("/api/v1/appointments")
@Tag(name = "Appointments")
public class AppointmentController {

  private final BookingService bookingService;

  public AppointmentController(BookingService bookingService) {
    this.bookingService = bookingService;
  }

  @PostMapping
  @Operation(summary = "Book a service appointment",
      description = "201 with Location on success. 400 invalid input or off-grid start; 404 unknown "
          + "dealership, vehicle or service type; 409 not bookable with reasons[]; 422 business rule "
          + "violation (past, beyond 90 days, outside opening hours).")
  public ResponseEntity<AppointmentDetails> book(@Valid @RequestBody CreateAppointmentRequest request) {
    AppointmentDetails booked = bookingService.book(new BookingCommand(
        request.dealershipId(), request.vehicleId(), request.serviceTypeId(), request.startTime()));
    URI location = ServletUriComponentsBuilder.fromCurrentRequest()
        .path("/{id}").buildAndExpand(booked.id()).toUri();
    return ResponseEntity.created(location).body(booked);
  }

  @GetMapping("/{id}")
  @Operation(summary = "Get an appointment")
  public AppointmentDetails get(@PathVariable long id) {
    return bookingService.get(id);
  }

  @PostMapping("/{id}/cancel")
  @Operation(summary = "Cancel an appointment",
      description = "Frees the technician and bay. 409 if already cancelled, 422 if it has already started.")
  public AppointmentDetails cancel(@PathVariable long id) {
    return bookingService.cancel(id);
  }
}
