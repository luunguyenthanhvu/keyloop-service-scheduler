package vuluu.com.keyloopservicescheduler.booking.service;

/**
 * Test seam around each insert attempt (P-3, T3.4). Production uses {@link NoOpBookingAttemptListener}. Tests
 * replace it to widen the race window (P-4), insert a competing appointment before attempt 1 (forced races, T3.6),
 * or check that the database really stopped a loser (T3.5).
 */
public interface BookingAttemptListener {

  /** Called just before attempt {@code attempt} (1-based) opens its write transaction. */
  void beforeInsert(int attempt, long technicianId, long bayId);

  /** Called when attempt {@code attempt} was refused by one of our exclusion constraints. */
  void onClash(int attempt, ResourceClash clash);
}
