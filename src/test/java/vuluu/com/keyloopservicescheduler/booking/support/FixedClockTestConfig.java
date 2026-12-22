package vuluu.com.keyloopservicescheduler.booking.support;

import java.time.Instant;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * "Now" for API tests (OQ-21): Monday 2027-01-04 00:00 UTC unless a test moves the {@link TestClock}. Bookings use
 * Tuesday 2027-01-05 (London = UTC).
 */
@TestConfiguration(proxyBeanMethods = false)
public class FixedClockTestConfig {

  public static final Instant NOW = Instant.parse("2027-01-04T00:00:00Z");

  @Bean
  @Primary
  TestClock testClock() {
    return new TestClock();
  }
}
