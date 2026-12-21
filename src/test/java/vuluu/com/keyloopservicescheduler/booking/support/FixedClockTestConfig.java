package vuluu.com.keyloopservicescheduler.booking.support;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Fixed "now" for API tests (OQ-21): Monday 2027-01-04 00:00 UTC. Bookings use Tuesday 2027-01-05 (London = UTC). */
@TestConfiguration(proxyBeanMethods = false)
public class FixedClockTestConfig {

  public static final Instant NOW = Instant.parse("2027-01-04T00:00:00Z");

  @Bean
  @Primary
  Clock fixedClock() {
    return Clock.fixed(NOW, ZoneOffset.UTC);
  }
}
