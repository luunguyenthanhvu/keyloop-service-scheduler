package vuluu.com.keyloopservicescheduler.booking.support;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * The injected {@link Clock} of the API tests (OQ-21). Fixed at {@link FixedClockTestConfig#NOW} unless a test moves
 * it with {@link #set}; {@link AbstractApiIT} resets it before every test, so tests stay independent. Lets API tests
 * cover "now" inside a day (starts before now), a DST day far ahead, an appointment that has started, and sub-
 * microsecond instants.
 */
public class TestClock extends Clock {

  private volatile Instant now = FixedClockTestConfig.NOW;

  public void set(String isoInstant) {
    this.now = Instant.parse(isoInstant);
  }

  public void reset() {
    this.now = FixedClockTestConfig.NOW;
  }

  @Override
  public Instant instant() {
    return now;
  }

  @Override
  public ZoneId getZone() {
    return ZoneOffset.UTC;
  }

  @Override
  public Clock withZone(ZoneId zone) {
    throw new UnsupportedOperationException("the application reads instants only");
  }
}
