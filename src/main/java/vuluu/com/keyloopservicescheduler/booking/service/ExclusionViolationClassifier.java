package vuluu.com.keyloopservicescheduler.booking.service;

import java.util.Optional;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;

/**
 * Tells whether a failed appointment insert lost a race, and to which resource (T3.2, OQ-8, D3-2). Reads the SQLSTATE
 * and the constraint name from the PostgreSQL error itself ({@link PSQLException} in the cause chain), never from
 * message text. Two cases count:
 * <ul>
 *   <li>SQLSTATE 23P01 (exclusion_violation) on one of our constraints -> TECHNICIAN, BAY or VEHICLE (OQ-8);</li>
 *   <li>SQLSTATE 40P01 (deadlock_detected) -> DEADLOCK (D3-2). The insert is the only statement of its transaction
 *       that takes locks, so a deadlock there is two conflicting inserts waiting on each other.</li>
 * </ul>
 * Anything else gives {@code Optional.empty()} and the caller rethrows it (500).
 */
public final class ExclusionViolationClassifier {

  /** PostgreSQL SQLSTATE exclusion_violation. */
  static final String EXCLUSION_VIOLATION = "23P01";
  /** PostgreSQL SQLSTATE deadlock_detected (D3-2). */
  static final String DEADLOCK_DETECTED = "40P01";

  private ExclusionViolationClassifier() {
  }

  public static Optional<ResourceClash> classify(Throwable failure) {
    for (Throwable t = failure; t != null; t = t.getCause() == t ? null : t.getCause()) {
      if (t instanceof PSQLException psql) {
        return classify(psql);
      }
    }
    return Optional.empty();
  }

  private static Optional<ResourceClash> classify(PSQLException psql) {
    ServerErrorMessage server = psql.getServerErrorMessage();
    if (server == null) {
      return Optional.empty();
    }
    if (DEADLOCK_DETECTED.equals(server.getSQLState())) {
      return Optional.of(ResourceClash.DEADLOCK);
    }
    if (!EXCLUSION_VIOLATION.equals(server.getSQLState())) {
      return Optional.empty();
    }
    String constraint = server.getConstraint();
    for (ResourceClash clash : ResourceClash.values()) {
      if (clash.constraintName() != null && clash.constraintName().equals(constraint)) {
        return Optional.of(clash);
      }
    }
    return Optional.empty();
  }
}
