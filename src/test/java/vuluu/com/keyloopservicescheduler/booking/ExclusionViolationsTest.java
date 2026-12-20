package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.dao.DataIntegrityViolationException;
import vuluu.com.keyloopservicescheduler.booking.ExclusionViolations.Resource;

class ExclusionViolationsTest {

  private static PSQLException serverError(String sqlState, String constraint) {
    // ServerErrorMessage fields are NUL-separated, each prefixed by its field code (C = SQLSTATE, n = constraint).
    return new PSQLException(new ServerErrorMessage(
        "SERROR\u0000C" + sqlState + "\u0000Mconflicting key value\u0000n" + constraint + "\u0000"));
  }

  @Test
  void findsTheClashingResourceDeepInTheCauseChain() {
    RuntimeException wrapped = new DataIntegrityViolationException("could not execute statement",
        new RuntimeException("hibernate", serverError("23P01", "appointment_bay_no_overlap")));

    assertThat(ExclusionViolations.clashingResource(wrapped)).contains(Resource.BAY);
  }

  @Test
  void mapsEachConstraintName() {
    assertThat(ExclusionViolations.clashingResource(serverError("23P01", "appointment_technician_no_overlap")))
        .contains(Resource.TECHNICIAN);
    assertThat(ExclusionViolations.clashingResource(serverError("23P01", "appointment_vehicle_no_overlap")))
        .contains(Resource.VEHICLE);
  }

  @Test
  void ignoresOtherErrors() {
    assertThat(ExclusionViolations.clashingResource(serverError("23503", "appointment_vehicle_id_fkey"))).isEmpty();
    assertThat(ExclusionViolations.clashingResource(serverError("23P01", "some_other_constraint"))).isEmpty();
    assertThat(ExclusionViolations.clashingResource(new SQLException("x", "23P01"))).isEmpty();
    assertThat(ExclusionViolations.clashingResource(new IllegalStateException())).isEmpty();
  }
}
