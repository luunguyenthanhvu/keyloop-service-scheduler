package vuluu.com.keyloopservicescheduler.booking;

/**
 * Called just before each insert attempt. Production uses NO_OP. Tests use it to force the race
 * "pre-check saw a free slot, then another booking took it" deterministically (OQ-6 forced-race test).
 */
@FunctionalInterface
public interface BookingAttemptListener {

  BookingAttemptListener NO_OP = (attempt, technicianId, bayId) -> { };

  void beforeInsert(int attempt, long technicianId, long bayId);
}
