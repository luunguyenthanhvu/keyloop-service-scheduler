package vuluu.com.keyloopservicescheduler.booking.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import vuluu.com.keyloopservicescheduler.AbstractIntegrationTest;

/**
 * MockMvc on the full context, real PostgreSQL 16 (Testcontainers), fixed clock, fresh data per test, recording
 * booking-attempt listener (P-3).
 */
@Import({FixedClockTestConfig.class, AttemptListenerTestConfig.class})
public abstract class AbstractApiIT extends AbstractIntegrationTest {

  @Autowired
  WebApplicationContext context;

  @Autowired
  protected JdbcTemplate jdbc;

  /** The P-3 test seam; reset before every test. */
  @Autowired
  protected RecordingAttemptListener attempts;

  protected MockMvc mvc;
  protected BookingFixture fx;

  @BeforeEach
  void setUpApi() {
    mvc = MockMvcBuilders.webAppContextSetup(context).build();
    fx = BookingFixture.fresh(jdbc);
    attempts.reset();
  }

  protected ResultActions book(long vehicleId, long serviceTypeId, long dealershipId, String startTime)
      throws Exception {
    return postJson("""
        {"vehicleId": %d, "serviceTypeId": %d, "dealershipId": %d, "startTime": "%s"}"""
        .formatted(vehicleId, serviceTypeId, dealershipId, startTime));
  }

  protected ResultActions postJson(String body) throws Exception {
    return mvc.perform(post("/api/v1/appointments").contentType(MediaType.APPLICATION_JSON).content(body));
  }
}
