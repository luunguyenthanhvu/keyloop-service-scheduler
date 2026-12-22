package vuluu.com.keyloopservicescheduler.booking.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * T3.2 / OQ-8: the SQLSTATE and the constraint name come from the PostgreSQL error fields, never from message text.
 * The errors are built the way the driver builds them, from the server's protocol fields (S, C, M, n, ...).
 */
class ExclusionViolationClassifierTest {

  @ParameterizedTest(name = "{0}")
  @EnumSource(value = ResourceClash.class, names = "DEADLOCK", mode = EnumSource.Mode.EXCLUDE)
  @DisplayName("OQ-8/OQ-20/T3.2: 23P01 on each of our constraints -> its clash type, through the Spring chain")
  void ourConstraints(ResourceClash clash) {
    assertThat(ExclusionViolationClassifier.classify(wrapped(psql("23P01", clash.constraintName()))))
        .contains(clash);
  }

  @Test
  @DisplayName("D3-2: SQLSTATE 40P01 (deadlock), as Spring throws it (CannotAcquireLockException) -> DEADLOCK")
  void deadlock() {
    PSQLException psql = new PSQLException(new ServerErrorMessage(
        "SERROR\0C40P01\0Mdeadlock detected\0WVwhile checking exclusion constraint\0"));
    assertThat(ExclusionViolationClassifier.classify(new CannotAcquireLockException("could not execute statement",
        new org.hibernate.exception.LockAcquisitionException("insert failed", psql)))).contains(ResourceClash.DEADLOCK);
  }

  @Test
  @DisplayName("OQ-8: 23P01 on another constraint (opening_hours_no_overlap) is not ours -> empty (500)")
  void otherExclusionConstraint() {
    assertThat(ExclusionViolationClassifier.classify(wrapped(psql("23P01", "opening_hours_no_overlap")))).isEmpty();
  }

  @Test
  @DisplayName("OQ-8: our constraint name with another SQLSTATE (23505) -> empty, the name alone is not enough")
  void otherSqlState() {
    assertThat(ExclusionViolationClassifier.classify(
        wrapped(psql("23505", ResourceClash.TECHNICIAN.constraintName())))).isEmpty();
  }

  @Test
  @DisplayName("OQ-8: the constraint name only in the message text, not in the constraint field -> empty")
  void nameOnlyInMessageText() {
    PSQLException psql = new PSQLException(new ServerErrorMessage(
        "SERROR\0C23P01\0Mconflicting key value violates exclusion constraint "
            + "\"appointment_technician_no_overlap\"\0"));
    assertThat(ExclusionViolationClassifier.classify(wrapped(psql))).isEmpty();
  }

  @Test
  @DisplayName("OQ-8: no PSQLException in the cause chain -> empty")
  void noPostgresError() {
    assertThat(ExclusionViolationClassifier.classify(new DataIntegrityViolationException("x",
        new SQLException("appointment_technician_no_overlap", "23P01")))).isEmpty();
  }

  /** A PostgreSQL error as the driver builds it from the server's fields. */
  private static PSQLException psql(String sqlState, String constraint) {
    return new PSQLException(new ServerErrorMessage(
        "SERROR\0C" + sqlState + "\0Mconstraint violated\0sscheduler\0tappointment\0n" + constraint + "\0"));
  }

  /** The chain Spring Data hands to the service: DataIntegrityViolationException -> Hibernate -> PSQLException. */
  private static DataIntegrityViolationException wrapped(PSQLException psql) {
    return new DataIntegrityViolationException("could not execute statement",
        new org.hibernate.exception.ConstraintViolationException("insert failed", psql, null));
  }
}
