package vuluu.com.keyloopservicescheduler.booking.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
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
