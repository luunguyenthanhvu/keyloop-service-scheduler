package vuluu.com.keyloopservicescheduler.booking.service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** The half-open interval {@code [startAt, endAt)} of one appointment (OQ-2), with the dealership's zone (OQ-1). */
public record TimeSlot(Instant startAt, Instant endAt, ZoneId zone) {

  public LocalDateTime localStart() {
    return LocalDateTime.ofInstant(startAt, zone);
  }

  public LocalDateTime localEnd() {
    return LocalDateTime.ofInstant(endAt, zone);
  }
}
