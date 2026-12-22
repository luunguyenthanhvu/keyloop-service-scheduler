package vuluu.com.keyloopservicescheduler.booking.support;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import vuluu.com.keyloopservicescheduler.booking.service.BookingAttemptListener;
import vuluu.com.keyloopservicescheduler.booking.service.ResourceClash;

/**
 * Test-only {@link BookingAttemptListener} (P-3, T3.4): records every call and runs an optional hook before each
 * insert (and an optional delay inside each cancel, T4.1), used for the P-4 delay and for inserting a competing appointment (T3.6). Thread-safe, because the
 * natural race test calls it from several threads. {@link AbstractApiIT} resets it before every test.
 */
public class RecordingAttemptListener implements BookingAttemptListener {

  /** Runs before an insert attempt; may sleep or write to the database. */
  @FunctionalInterface
  public interface BeforeInsertHook {
    void run(int attempt, long technicianId, long bayId) throws Exception;
  }

  /** Runs inside an attempt's write transaction, right after its Idempotency-Key row was inserted (T6.2). */
  @FunctionalInterface
  public interface AfterKeyInsertHook {
    void run(int attempt) throws Exception;
  }

  public record Attempt(int attempt, long technicianId, long bayId) {
  }

  public record Clash(int attempt, ResourceClash clash) {
  }

  private final List<Attempt> attempts = new CopyOnWriteArrayList<>();
  private final List<Clash> clashes = new CopyOnWriteArrayList<>();
  private volatile BeforeInsertHook hook = (attempt, technicianId, bayId) -> { };
  private volatile long cancelDelayMillis;
  private volatile AfterKeyInsertHook afterKeyInsert = attempt -> { };

  public void beforeInsertDo(BeforeInsertHook hook) {
    this.hook = hook;
  }

  /** T6.2: runs while the attempt holds its uncommitted Idempotency-Key row (forced same-key races). */
  public void afterIdempotencyKeyInsertDo(AfterKeyInsertHook hook) {
    this.afterKeyInsert = hook;
  }

  /**
   * Sleeps this long after the cancel transaction has locked and read the appointment (T4.1, D4-1), so two parallel
   * cancels really overlap: with the row lock the second waits; without it both read CONFIRMED.
   */
  public void cancelDelay(long millis) {
    this.cancelDelayMillis = millis;
  }

  public void reset() {
    attempts.clear();
    clashes.clear();
    hook = (attempt, technicianId, bayId) -> { };
    cancelDelayMillis = 0;
    afterKeyInsert = attempt -> { };
  }

  public List<Attempt> attempts() {
    return List.copyOf(attempts);
  }

  public List<Clash> clashes() {
    return List.copyOf(clashes);
  }

  @Override
  public void beforeInsert(int attempt, long technicianId, long bayId) {
    attempts.add(new Attempt(attempt, technicianId, bayId));
    try {
      hook.run(attempt, technicianId, bayId);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    } catch (Exception e) {
      throw new IllegalStateException("beforeInsert hook failed", e);
    }
  }

  @Override
  public void onClash(int attempt, ResourceClash clash) {
    clashes.add(new Clash(attempt, clash));
  }

  @Override
  public void afterIdempotencyKeyInsert(int attempt) {
    try {
      afterKeyInsert.run(attempt);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    } catch (Exception e) {
      throw new IllegalStateException("afterIdempotencyKeyInsert hook failed", e);
    }
  }

  @Override
  public void afterCancelLock(long appointmentId) {
    if (cancelDelayMillis > 0) {
      try {
        Thread.sleep(cancelDelayMillis);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException(e);
      }
    }
  }
}
