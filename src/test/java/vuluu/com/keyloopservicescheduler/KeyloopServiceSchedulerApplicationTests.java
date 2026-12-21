package vuluu.com.keyloopservicescheduler;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Phase 0 spike: the context starts and tests really run on PostgreSQL 16, not an in-memory database (OQ-25). */
class KeyloopServiceSchedulerApplicationTests extends AbstractIntegrationTest {

  @Autowired
  JdbcTemplate jdbcTemplate;

  @Test
  void contextLoadsOnPostgres16() {
    String version = jdbcTemplate.queryForObject("select version()", String.class);
    assertThat(version).startsWith("PostgreSQL 16");
  }
}
