package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.MDC;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import vuluu.com.keyloopservicescheduler.booking.support.AbstractApiIT;
import vuluu.com.keyloopservicescheduler.common.observability.RequestIdFilter;

/**
 * X-Request-Id over HTTP (OQ-24, T5.1, D5-1): echoed or generated on every status the API returns, equal to the
 * ProblemDetail {@code requestId}, and never left in the MDC. Now = Mon 2027-01-04 00:00Z (TestClock).
 */
@Import(RequestIdApiIT.FailingController.class)
class RequestIdApiIT extends AbstractApiIT {

  static final String TUE_0900 = "2027-01-05T09:00:00Z";
  static final String SAFE_ID = "client-req-42";

  /** Test-only endpoints: the only way to reach the 500 and 503 paths over HTTP without breaking production code. */
  @RestController
  static class FailingController {
    @GetMapping("/test/fail")
    String fail() {
      throw new IllegalStateException("forced failure for the 500 path");
    }

    /** D5-11: what Spring throws when the database cannot be reached. */
    @GetMapping("/test/unavailable")
    String unavailable() {
      throw new DataAccessResourceFailureException("Connection to db:5432 refused");
    }
  }

  @AfterEach
  void mdcIsEmptyAfterEveryRequest() {
    // D5-1: MockMvc runs the filter on this thread, so a missing finally would leave the id here.
    assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
  }

  /** Every status the API returns, built on fresh data. */
  static Stream<Arguments> statuses() {
    return Stream.of(
        Arguments.of("201 booked", 201),
        Arguments.of("400 bad JSON (Spring MVC)", 400),
        Arguments.of("404 unknown route (Spring MVC)", 404),
        Arguments.of("405 wrong method (Spring MVC)", 405),
        Arguments.of("409 not bookable", 409),
        Arguments.of("422 business rule", 422),
        Arguments.of("500 unexpected", 500),
        Arguments.of("503 database unavailable", 503));
  }

  MockHttpServletRequestBuilder requestFor(int status) {
    String booking = """
        {"vehicleId": %d, "serviceTypeId": %d, "dealershipId": %d, "startTime": "%s"}""";
    return switch (status) {
      case 201 -> {
        fx.technician("Tech", fx.generalSkill);
        fx.bay("Bay", "GENERAL");
        yield post("/api/v1/appointments").contentType(MediaType.APPLICATION_JSON)
            .content(booking.formatted(fx.vehicle1, fx.oil, fx.london, TUE_0900));
      }
      case 400 -> post("/api/v1/appointments").contentType(MediaType.APPLICATION_JSON).content("{not json");
      case 404 -> get("/api/v1/no-such-route");
      case 405 -> delete("/api/v1/appointments");
      // No technician and no bay: 409 NOT_BOOKABLE.
      case 409 -> post("/api/v1/appointments").contentType(MediaType.APPLICATION_JSON)
          .content(booking.formatted(fx.vehicle1, fx.oil, fx.london, TUE_0900));
      // Before "now": 422 START_TIME_IN_PAST.
      case 422 -> post("/api/v1/appointments").contentType(MediaType.APPLICATION_JSON)
          .content(booking.formatted(fx.vehicle1, fx.oil, fx.london, "2027-01-01T09:00:00Z"));
      case 500 -> get("/test/fail");
      case 503 -> get("/test/unavailable");
      default -> throw new IllegalArgumentException("no request for " + status);
    };
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("statuses")
  @DisplayName("OQ-24/D5-1: a valid X-Request-Id is echoed unchanged on every status")
  void validIdEchoed(String label, int status) throws Exception {
    MockHttpServletResponse response =
        mvc.perform(requestFor(status).header(RequestIdFilter.HEADER, SAFE_ID)).andReturn().getResponse();

    assertThat(response.getStatus()).isEqualTo(status);
    assertThat(response.getHeader(RequestIdFilter.HEADER)).isEqualTo(SAFE_ID);
    if (status >= 400) {
      // D5-1: the RFC 9457 body quotes the same id.
      assertThat((String) JsonPath.read(response.getContentAsString(), "$.requestId")).isEqualTo(SAFE_ID);
    }
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("statuses")
  @DisplayName("OQ-24/D5-1: no X-Request-Id -> a generated UUID in the header (and the ProblemDetail) on every status")
  void missingIdGenerated(String label, int status) throws Exception {
    MockHttpServletResponse response = mvc.perform(requestFor(status)).andReturn().getResponse();

    assertThat(response.getStatus()).isEqualTo(status);
    String generated = response.getHeader(RequestIdFilter.HEADER);
    assertThat(UUID.fromString(generated).toString()).isEqualTo(generated);
    if (status >= 400) {
      assertThat((String) JsonPath.read(response.getContentAsString(), "$.requestId")).isEqualTo(generated);
    }
  }

  @Test
  @DisplayName("D5-11: a temporary DB failure over HTTP -> 503 SERVICE_UNAVAILABLE, Retry-After, requestId, no cause")
  void serviceUnavailable() throws Exception {
    MockHttpServletResponse response = mvc.perform(requestFor(503).header(RequestIdFilter.HEADER, SAFE_ID))
        .andReturn().getResponse();

    assertThat(response.getStatus()).isEqualTo(503);
    assertThat(response.getHeader("Retry-After")).isEqualTo("5");
    assertThat(response.getContentType()).startsWith("application/problem+json");
    String body = response.getContentAsString();
    assertThat((String) JsonPath.read(body, "$.code")).isEqualTo("SERVICE_UNAVAILABLE");
    assertThat((String) JsonPath.read(body, "$.requestId")).isEqualTo(SAFE_ID);
    assertThat(body).doesNotContain("5432");
  }

  @Test
  @DisplayName("OQ-24/T5.1: an id with CR/LF (log injection) is replaced by a UUID and never echoed, header or body")
  void injectionAttemptReplaced() throws Exception {
    String attack = "abc\r\n{\"level\":\"ERROR\",\"message\":\"forged\"}";
    MockHttpServletResponse response = mvc.perform(requestFor(409).header(RequestIdFilter.HEADER, attack))
        .andReturn().getResponse();

    assertThat(response.getStatus()).isEqualTo(409);
    String id = response.getHeader(RequestIdFilter.HEADER);
    assertThat(UUID.fromString(id).toString()).isEqualTo(id);
    assertThat(response.getContentAsString()).doesNotContain("forged").contains(id);
  }
}
