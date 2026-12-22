package vuluu.com.keyloopservicescheduler.booking.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManagerFactory;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import vuluu.com.keyloopservicescheduler.AbstractIntegrationTest;
import vuluu.com.keyloopservicescheduler.common.observability.RequestIdFilter;

/**
 * MockMvc on the full context, real PostgreSQL 16 (Testcontainers), fixed clock, fresh data per test, recording
 * booking-attempt listener (P-3), production request id filter (T5.1).
 */
@Import({FixedClockTestConfig.class, AttemptListenerTestConfig.class})
@TestPropertySource(properties = {
    "spring.jpa.properties.hibernate.generate_statistics=true",
    "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=WARN"})
public abstract class AbstractApiIT extends AbstractIntegrationTest {

  @Autowired
  WebApplicationContext context;

  @Autowired
  protected JdbcTemplate jdbc;

  /** The injected clock (OQ-21); back at {@link FixedClockTestConfig#NOW} before every test. */
  @Autowired
  protected TestClock clock;

  /** Hibernate statistics, to count SQL statements (OQ-7, D4-6); enabled for the API tests only. */
  @Autowired
  protected EntityManagerFactory entityManagerFactory;

  /** The P-3 test seam; reset before every test. */
  @Autowired
  protected RecordingAttemptListener attempts;

  protected MockMvc mvc;
  protected BookingFixture fx;

  @BeforeEach
  void setUpApi() {
    // MockMvc applies no servlet filter by default; add the production request id filter so every API test runs
    // through it as a real request would (OQ-24, T5.1).
    mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(context.getBean(RequestIdFilter.class)).build();
    fx = BookingFixture.fresh(jdbc);
    attempts.reset();
    clock.reset();
  }

  /** Runs {@code action} and returns the number of SQL statements Hibernate prepared for it. */
  protected long statementsFor(ThrowingRunnable action) throws Exception {
    Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    statistics.clear();
    action.run();
    return statistics.getPrepareStatementCount();
  }

  @FunctionalInterface
  protected interface ThrowingRunnable {
    void run() throws Exception;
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

  /** T6.2: {@link #book} with an {@code Idempotency-Key} header (OQ-18). */
  protected ResultActions bookWithKey(String key, long vehicleId, long serviceTypeId, long dealershipId,
      String startTime) throws Exception {
    return postJsonWithKey(key, """
        {"vehicleId": %d, "serviceTypeId": %d, "dealershipId": %d, "startTime": "%s"}"""
        .formatted(vehicleId, serviceTypeId, dealershipId, startTime));
  }

  /** T6.2: {@link #postJson} with an {@code Idempotency-Key} header (OQ-18). */
  protected ResultActions postJsonWithKey(String key, String body) throws Exception {
    return mvc.perform(post("/api/v1/appointments").header("Idempotency-Key", key)
        .contentType(MediaType.APPLICATION_JSON).content(body));
  }

  /** F3: cancel (OQ-19). */
  protected ResultActions cancel(long appointmentId) throws Exception {
    return mvc.perform(post("/api/v1/appointments/{id}/cancel", appointmentId));
  }

  protected ResultActions getAppointment(long appointmentId) throws Exception {
    return mvc.perform(get("/api/v1/appointments/{id}", appointmentId));
  }

  /** F4: day availability (OQ-7); {@code vehicleId} may be null. */
  protected ResultActions availability(long dealershipId, long serviceTypeId, String date, Long vehicleId)
      throws Exception {
    MockHttpServletRequestBuilder request = get("/api/v1/dealerships/{id}/availability", dealershipId)
        .param("serviceTypeId", String.valueOf(serviceTypeId))
        .param("date", date);
    if (vehicleId != null) {
      request.param("vehicleId", String.valueOf(vehicleId));
    }
    return mvc.perform(request);
  }

  /** The UTC {@code startTime} of every listed start, in order (T4.2). */
  protected List<String> listedStarts(long dealershipId, long serviceTypeId, String date, Long vehicleId)
      throws Exception {
    String body = availability(dealershipId, serviceTypeId, date, vehicleId)
        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    return JsonPath.read(body, "$.startTimes[*].startTime");
  }

  /** The id from a 201 booking response. */
  protected long idOf(ResultActions created) throws Exception {
    return ((Number) JsonPath.read(created.andExpect(status().isCreated()).andReturn().getResponse()
        .getContentAsString(), "$.id")).longValue();
  }
}
