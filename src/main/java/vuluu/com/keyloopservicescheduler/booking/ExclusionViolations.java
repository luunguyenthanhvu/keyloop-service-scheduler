package vuluu.com.keyloopservicescheduler.booking;

import java.sql.SQLException;
import java.util.Optional;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;

/**
 * Detects a PostgreSQL exclusion-constraint violation (SQLSTATE 23P01) anywhere in an exception's
 * cause chain and returns the violated constraint. The name is read from the server error
 * message, not parsed from message text (OQ-8).
 */
public final class ExclusionViolations {

  public static final String SQLSTATE_EXCLUSION_VIOLATION = "23P01";

  private ExclusionViolations() {
  }

  public enum Resource {
    TECHNICIAN("appointment_technician_no_overlap"),
    BAY("appointment_bay_no_overlap"),
    VEHICLE("appointment_vehicle_no_overlap");

    private final String constraintName;

    Resource(String constraintName) {
      this.constraintName = constraintName;
    }

    public String constraintName() {
      return constraintName;
    }

    static Optional<Resource> byConstraintName(String name) {
      for (Resource r : values()) {
        if (r.constraintName.equals(name)) {
          return Optional.of(r);
        }
      }
      return Optional.empty();
    }
  }

  /** The clashing resource, or empty if this is not one of our three exclusion constraints. */
  public static Optional<Resource> clashingResource(Throwable error) {
    for (Throwable t = error; t != null; t = t.getCause()) {
      if (t instanceof SQLException sql && SQLSTATE_EXCLUSION_VIOLATION.equals(sql.getSQLState())) {
        return constraintName(sql).flatMap(Resource::byConstraintName);
      }
      if (t.getCause() == t) {
        break;
      }
    }
    return Optional.empty();
  }

  private static Optional<String> constraintName(SQLException sql) {
    for (SQLException e = sql; e != null; e = e.getNextException()) {
      if (e instanceof PSQLException psql) {
        ServerErrorMessage msg = psql.getServerErrorMessage();
        if (msg != null && msg.getConstraint() != null) {
          return Optional.of(msg.getConstraint());
        }
      }
    }
    return Optional.empty();
  }
}
