package vuluu.com.keyloopservicescheduler.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import vuluu.com.keyloopservicescheduler.booking.BookingAttemptListener;

@Configuration
public class AppConfig {

  /** Injected everywhere "now" is needed, so tests can control time (OQ-21). */
  @Bean
  public Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  public BookingAttemptListener bookingAttemptListener() {
    return BookingAttemptListener.NO_OP;
  }

  @Bean
  public OpenAPI schedulerOpenApi() {
    return new OpenAPI().info(new Info()
        .title("Unified Service Scheduler API")
        .version("v1")
        .description("""
            Keyloop technical assessment, Scenario A. Book a service appointment for a vehicle,
            service type and dealership at a desired start time. The system assigns a qualified
            technician and a compatible service bay that are both free for the whole service
            duration. Errors use RFC 9457 problem details with a machine-readable 'code' and,
            for 409, a 'reasons' list."""));
  }
}
