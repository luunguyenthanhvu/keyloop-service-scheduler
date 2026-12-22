package vuluu.com.keyloopservicescheduler.booking.service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;

/** The half-open interval {@code [startAt, endAt)} of one appointment (OQ-2), with the dealership's zone (OQ-1). */
public record TimeSlot(Instant startAt, Instant endAt, ZoneId zone) {

  public LocalDateTime localStart() {
    return LocalDateTime.ofInstant(startAt, zone);
  }

  public LocalDateTime localEnd() {
    return LocalDateTime.ofInstant(endAt, zone);
  }

  /** Local start with the zone's offset at that instant (D4-7): unambiguous on a DST fall-back day. */
  public OffsetDateTime offsetStart() {
    return OffsetDateTime.ofInstant(startAt, zone);
  }

  public OffsetDateTime offsetEnd() {
    return OffsetDateTime.ofInstant(endAt, zone);
  }

  /**
   * Half-open overlap with {@code [otherStart, otherEnd)} (OQ-2): the Java form of the JPQL rule
   * {@code startAt < :end AND endAt > :start} (P-2) and of the exclusion constraints' {@code tstzrange(.., '[)')}.
   * Used only by the in-memory slot engine (OQ-7 forbids one query per slot); T4.3 checks that it agrees with booking.
   */
  public boolean overlaps(Instant otherStart, Instant otherEnd) {
    return startAt.isBefore(otherEnd) && endAt.isAfter(otherStart);
  }
}
