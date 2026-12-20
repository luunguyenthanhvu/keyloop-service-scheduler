package vuluu.com.keyloopservicescheduler.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/**
 * Booking metrics (OQ-24). Tag values are bounded enums only, to keep cardinality low.
 * <ul>
 *   <li>booking.outcome{result=confirmed|rejected|invalid, reason=...}</li>
 *   <li>booking.duration: time spent in the booking path</li>
 *   <li>booking.retry{resource=TECHNICIAN|BAY|VEHICLE}: insert attempts lost to a concurrent booking</li>
 * </ul>
 */
@Component
public class BookingMetrics {

  private final MeterRegistry registry;
  private final Timer bookingTimer;

  public BookingMetrics(MeterRegistry registry) {
    this.registry = registry;
    this.bookingTimer = Timer.builder("booking.duration")
        .description("Time spent handling a booking request")
        .register(registry);
  }

  public <T> T timeBooking(Supplier<T> booking) {
    return bookingTimer.record(booking);
  }

  public void outcome(String result, String reason) {
    Counter.builder("booking.outcome")
        .description("Booking requests by outcome and reason")
        .tag("result", result)
        .tag("reason", reason)
        .register(registry)
        .increment();
  }

  public void retry(String resource) {
    Counter.builder("booking.retry")
        .description("Insert attempts that lost a race to a concurrent booking")
        .tag("resource", resource)
        .register(registry)
        .increment();
  }
}
