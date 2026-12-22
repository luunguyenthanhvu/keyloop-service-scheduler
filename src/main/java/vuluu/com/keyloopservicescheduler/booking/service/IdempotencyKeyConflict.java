package vuluu.com.keyloopservicescheduler.booking.service;

import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;

/**
 * Tells whether an insert attempt failed because another request committed the same Idempotency-Key first (OQ-18,
 * T6.2, D6-6): SQLSTATE 23505 (unique_violation) on the constraint {@value #CONSTRAINT}, both read from the
 * PostgreSQL error itself ({@link PSQLException} in the cause chain), never from message text. The same approach as
 * {@link ExclusionViolationClassifier}, which stays unchanged (Phase 6 review: no edits to earlier-phase code).
 */
final class IdempotencyKeyConflict {

  /** PostgreSQL SQLSTATE unique_violation. */
  static final String UNIQUE_VIOLATION = "23505";
  /** The primary key of idempotency_key (V3). */
  static final String CONSTRAINT = "idempotency_key_pk";

  private IdempotencyKeyConflict() {
  }

  static boolean isKeyTaken(Throwable failure) {
    for (Throwable t = failure; t != null; t = t.getCause() == t ? null : t.getCause()) {
      if (t instanceof PSQLException psql) {
        ServerErrorMessage server = psql.getServerErrorMessage();
        return server != null && UNIQUE_VIOLATION.equals(server.getSQLState())
            && CONSTRAINT.equals(server.getConstraint());
      }
    }
    return false;
  }
}
