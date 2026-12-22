package vuluu.com.keyloopservicescheduler.booking.service;

import org.springframework.stereotype.Component;

/** Production {@link BookingAttemptListener}: does nothing (P-3). */
@Component
public class NoOpBookingAttemptListener implements BookingAttemptListener {

  @Override
  public void beforeInsert(int attempt, long technicianId, long bayId) {
    // no-op
  }

  @Override
  public void onClash(int attempt, ResourceClash clash) {
    // no-op
  }

  @Override
  public void afterIdempotencyKeyInsert(int attempt) {
    // no-op
  }

  @Override
  public void afterCancelLock(long appointmentId) {
    // no-op
  }
}
