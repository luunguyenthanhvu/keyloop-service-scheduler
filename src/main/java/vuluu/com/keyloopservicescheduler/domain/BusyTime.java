package vuluu.com.keyloopservicescheduler.domain;

import java.time.Instant;

/**
 * One row of a day load for the slot engine (OQ-7, T4.2): a resource (technician, bay or vehicle) and one of its
 * CONFIRMED appointments {@code [startAt, endAt)}. A resource with no appointment in the range comes back once with
 * {@code startAt} and {@code endAt} null (left join), so "exists but is free all day" is still visible.
 */
public record BusyTime(long resourceId, Instant startAt, Instant endAt) {

  /** True for the left-join row of a resource with no appointment in the range. */
  public boolean isFree() {
    return startAt == null;
  }
}
