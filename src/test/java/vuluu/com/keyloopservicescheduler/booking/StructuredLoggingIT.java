package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.logging.LoggingInitializationContext;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import vuluu.com.keyloopservicescheduler.booking.support.AbstractApiIT;
import vuluu.com.keyloopservicescheduler.common.observability.RequestIdFilter;

/**
 * JSON logs under the {@code json} profile (P-6, OQ-24, T5.2, D5-2, D5-3), checked on the real console output: each
 * captured line is parsed as JSON, not matched against the configuration. Now = Mon 2027-01-04 00:00Z (TestClock).
 *
 * <p>Spring Boot configures Logback once per JVM: a context started earlier in the same test run (plain console
 * logs) marks it initialized, and this class's {@code json} context would then keep the plain format. So the logging
 * system is reset before this class's context starts and set back to the default afterwards.
 */
@ActiveProfiles("json")
@ExtendWith(OutputCaptureExtension.class)
class StructuredLoggingIT extends AbstractApiIT {

  static final String TUE_0900 = "2027-01-05T09:00:00Z";
  static final String TUE_1000 = "2027-01-05T10:00:00Z";
  static final Set<String> BOOKING_OUTCOMES = Set.of("confirmed", "not_bookable", "rejected", "error");

  @BeforeAll
  static void resetLoggingSoTheJsonProfileApplies() {
    LoggingSystem.get(StructuredLoggingIT.class.getClassLoader()).cleanUp();
  }

  @AfterAll
  static void restoreDefaultLogging() {
    LoggingSystem logging = LoggingSystem.get(StructuredLoggingIT.class.getClassLoader());
    logging.cleanUp();
    // Boot copies logging.structured.format.console to this system property; left set, the default config is JSON.
    System.clearProperty("CONSOLE_LOG_STRUCTURED_FORMAT");
    logging.beforeInitialize();
    logging.initialize(new LoggingInitializationContext(new StandardEnvironment()), null, null);
  }

  MockHttpServletResponse book(String requestId, long vehicle, String start) throws Exception {
    return mvc.perform(post("/api/v1/appointments").contentType(MediaType.APPLICATION_JSON)
            .header(RequestIdFilter.HEADER, requestId)
            .content("""
                {"vehicleId": %d, "serviceTypeId": %d, "dealershipId": %d, "startTime": "%s"}"""
                .formatted(vehicle, fx.oil, fx.london, start)))
        .andReturn().getResponse();
  }

  /** Every captured line that is a JSON object, parsed. A line that starts with '{' but does not parse fails. */
  static List<Map<String, Object>> jsonLines(CapturedOutput output) {
    List<Map<String, Object>> lines = new ArrayList<>();
    for (String line : output.getOut().split("\\R")) {
      if (line.startsWith("{")) {
        lines.add(JsonPath.parse(line).json());
      }
    }
    return lines;
  }

  /** A field by its dotted ECS name, whether the formatter nests it ({"log":{"level":..}}) or not ("log.level"). */
  @SuppressWarnings("unchecked")
  static Object field(Map<String, Object> line, String dotted) {
    if (line.containsKey(dotted)) {
      return line.get(dotted);
    }
    Object current = line;
    for (String part : dotted.split("\\.")) {
      if (!(current instanceof Map<?, ?> map) || !map.containsKey(part)) {
        return null;
      }
      current = ((Map<String, Object>) map).get(part);
    }
    return current;
  }

  static String text(Map<String, Object> line, String dotted) {
    Object value = field(line, dotted);
    return value == null ? null : String.valueOf(value);
  }

  static List<Map<String, Object>> linesOf(CapturedOutput output, String requestId) {
    return jsonLines(output).stream().filter(l -> requestId.equals(text(l, "requestId"))).toList();
  }

  static List<Map<String, Object>> outcomeLines(CapturedOutput output, String requestId) {
    return linesOf(output, requestId).stream().filter(l -> {
      String outcome = text(l, "outcome");
      return outcome != null && BOOKING_OUTCOMES.contains(outcome);
    }).toList();
  }

  static List<Map<String, Object>> conflictLines(CapturedOutput output, String requestId) {
    return linesOf(output, requestId).stream().filter(l -> "conflict".equals(text(l, "outcome"))).toList();
  }

  @Test
  @DisplayName("P-6/D5-2: with json active, a booking line parses as ECS JSON and carries the MDC requestId as a field")
  void ecsLineWithRequestId(CapturedOutput output) throws Exception {
    fx.technician("Tech", fx.generalSkill);
    fx.bay("Bay", "GENERAL");

    assertThat(book("log-ecs-1", fx.vehicle1, TUE_0900).getStatus()).isEqualTo(201);

    List<Map<String, Object>> lines = outcomeLines(output, "log-ecs-1");
    assertThat(lines).hasSize(1);
    Map<String, Object> line = lines.getFirst();
    assertThat(field(line, "@timestamp")).isNotNull();
    assertThat(text(line, "log.level")).isEqualTo("INFO");
    assertThat(text(line, "service.name")).isEqualTo("keyloop-service-scheduler");
    assertThat(field(line, "ecs.version")).isNotNull();
    assertThat(text(line, "message")).startsWith("Booking confirmed appointmentId=");
    assertThat(text(line, "outcome")).isEqualTo("confirmed");
    assertThat(text(line, "attempts")).isEqualTo("1");
    assertThat(field(line, "appointmentId")).isNotNull();
    assertThat(field(line, "technicianId")).isNotNull();
    assertThat(field(line, "bayId")).isNotNull();
  }

  @Test
  @DisplayName("D5-3: exactly one outcome line per booking: 201 confirmed, 409 not_bookable with reasons, 422 rejected")
  void oneOutcomeLinePerBooking(CapturedOutput output) throws Exception {
    fx.technician("Tech", fx.generalSkill);
    fx.bay("Bay", "GENERAL");

    assertThat(book("log-201", fx.vehicle1, TUE_0900).getStatus()).isEqualTo(201);
    // Same technician and bay already taken by vehicle1: 409.
    assertThat(book("log-409", fx.vehicle2, TUE_0900).getStatus()).isEqualTo(409);
    assertThat(book("log-422", fx.vehicle2, "2027-01-01T09:00:00Z").getStatus()).isEqualTo(422);

    assertThat(outcomeLines(output, "log-201")).singleElement()
        .satisfies(l -> assertThat(text(l, "outcome")).isEqualTo("confirmed"));
    assertThat(outcomeLines(output, "log-409")).singleElement().satisfies(l -> {
      assertThat(text(l, "outcome")).isEqualTo("not_bookable");
      assertThat(text(l, "code")).isEqualTo("NOT_BOOKABLE");
      assertThat(text(l, "reasons")).isEqualTo("NO_QUALIFIED_TECHNICIAN_AVAILABLE,NO_BAY_AVAILABLE");
    });
    assertThat(outcomeLines(output, "log-422")).singleElement().satisfies(l -> {
      assertThat(text(l, "outcome")).isEqualTo("rejected");
      assertThat(text(l, "code")).isEqualTo("START_TIME_IN_PAST");
    });
    assertThat(conflictLines(output, "log-201")).isEmpty();
  }

  @Test
  @DisplayName("D5-3: one line per lost race (forced via P-3): technician conflict -> replaced, then one confirmed")
  void oneLinePerLostRaceReplaced(CapturedOutput output) throws Exception {
    long tech1 = fx.technician("Tech 1", fx.generalSkill);
    long tech2 = fx.technician("Tech 2", fx.generalSkill);
    fx.bay("Bay 1", "GENERAL");
    long bay2 = fx.bay("Bay 2", "GENERAL");
    // Before attempt 1, a competing booking takes the chosen technician (with the other bay): technician conflict.
    attempts.beforeInsertDo((attempt, technicianId, bayId) -> {
      if (attempt == 1) {
        fx.confirmed(technicianId, bay2, fx.vehicle2, TUE_0900, TUE_1000);
      }
    });

    assertThat(book("log-race-1", fx.vehicle1, TUE_0900).getStatus()).isEqualTo(201);

    assertThat(conflictLines(output, "log-race-1")).singleElement().satisfies(l -> {
      assertThat(text(l, "attempt")).isEqualTo("1");
      assertThat(text(l, "clash")).isEqualTo("TECHNICIAN");
      assertThat(text(l, "action")).isEqualTo("replaced");
      assertThat(text(l, "replacementId")).isEqualTo(String.valueOf(tech2));
    });
    assertThat(outcomeLines(output, "log-race-1")).singleElement().satisfies(l -> {
      assertThat(text(l, "outcome")).isEqualTo("confirmed");
      assertThat(text(l, "attempts")).isEqualTo("2");
      assertThat(text(l, "technicianId")).isEqualTo(String.valueOf(tech2));
    });
    assertThat(tech1).isNotEqualTo(tech2);
  }

  @Test
  @DisplayName("D5-3: one line per lost race (forced via P-3): nothing free -> gave_up, then one not_bookable line")
  void oneLinePerLostRaceGaveUp(CapturedOutput output) throws Exception {
    fx.technician("Tech", fx.generalSkill);
    fx.bay("Bay", "GENERAL");
    attempts.beforeInsertDo((attempt, technicianId, bayId) -> {
      if (attempt == 1) {
        fx.confirmed(technicianId, bayId, fx.vehicle2, TUE_0900, TUE_1000);
      }
    });

    assertThat(book("log-race-2", fx.vehicle1, TUE_0900).getStatus()).isEqualTo(409);

    assertThat(conflictLines(output, "log-race-2")).singleElement()
        .satisfies(l -> assertThat(text(l, "action")).isEqualTo("gave_up"));
    assertThat(outcomeLines(output, "log-race-2")).singleElement()
        .satisfies(l -> assertThat(text(l, "reasons")).isEqualTo("SLOT_TAKEN_CONCURRENTLY"));
  }

  @Test
  @DisplayName("D5-3: no VIN, customer name, email or phone anywhere in the output of booking, refusal, race, cancel")
  void noPersonalData(CapturedOutput output) throws Exception {
    jdbc.update("UPDATE customer SET email = 'owner.one@example.com', phone = '+44 20 7946 0001'");
    fx.technician("Tech", fx.generalSkill);
    fx.bay("Bay", "GENERAL");
    MockHttpServletResponse booked = book("log-pii-1", fx.vehicle1, TUE_0900);
    assertThat(booked.getStatus()).isEqualTo(201);
    // The response itself does contain the VIN: the check below is meaningful.
    assertThat(booked.getContentAsString()).contains("WVWZZZ1JZXW000001");
    book("log-pii-2", fx.vehicle1, TUE_0900);
    long id = ((Number) JsonPath.read(booked.getContentAsString(), "$.id")).longValue();
    cancel(id);
    cancel(id);

    assertThat(output.getOut() + output.getErr())
        .doesNotContain("WVWZZZ1JZXW000001", "WVWZZZ1JZXW000002", "5YJ3E1EA7KF317000")
        .doesNotContain("Owner One", "Owner Two")
        .doesNotContain("owner.one@example.com", "+44 20 7946 0001");
    // Sanity: the cancels were logged (ids only).
    assertThat(jsonLines(output).stream().map(l -> text(l, "outcome")).filter(Objects::nonNull))
        .contains("cancelled", "cancel_refused");
  }

  @Test
  @DisplayName("OQ-24/D5-1: two parallel requests keep their own request id in their log lines")
  void parallelRequestsKeepTheirIds(CapturedOutput output) throws Exception {
    fx.technician("Tech 1", fx.generalSkill);
    fx.technician("Tech 2", fx.generalSkill);
    fx.bay("Bay 1", "GENERAL");
    fx.bay("Bay 2", "GENERAL");
    // Both requests are inside book() at the same time.
    attempts.beforeInsertDo((attempt, technicianId, bayId) -> Thread.sleep(200));
    CountDownLatch go = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      Future<MockHttpServletResponse> a = pool.submit(() -> {
        go.await();
        return book("par-A", fx.vehicle1, TUE_0900);
      });
      Future<MockHttpServletResponse> b = pool.submit(() -> {
        go.await();
        return book("par-B", fx.vehicle3, TUE_1000);
      });
      go.countDown();
      MockHttpServletResponse ra = a.get();
      MockHttpServletResponse rb = b.get();

      assertThat(ra.getHeader(RequestIdFilter.HEADER)).isEqualTo("par-A");
      assertThat(rb.getHeader(RequestIdFilter.HEADER)).isEqualTo("par-B");
      String idA = String.valueOf((Number) JsonPath.read(ra.getContentAsString(), "$.id"));
      String idB = String.valueOf((Number) JsonPath.read(rb.getContentAsString(), "$.id"));
      assertThat(outcomeLines(output, "par-A")).singleElement()
          .satisfies(l -> assertThat(text(l, "appointmentId")).isEqualTo(idA));
      assertThat(outcomeLines(output, "par-B")).singleElement()
          .satisfies(l -> assertThat(text(l, "appointmentId")).isEqualTo(idB));
    } finally {
      pool.shutdownNow();
    }
  }
}
