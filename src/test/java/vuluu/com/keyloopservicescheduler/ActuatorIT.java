package vuluu.com.keyloopservicescheduler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import vuluu.com.keyloopservicescheduler.booking.support.AbstractApiIT;

/**
 * Actuator endpoints (OQ-24, D5-6, T5.3). Spring Boot turns metrics export off in tests; this class turns the
 * Prometheus export back on, so /actuator/prometheus answers as in production (separate cached context).
 */
@TestPropertySource(properties = {
    "management.defaults.metrics.export.enabled=true",
    "management.prometheus.metrics.export.enabled=true"})
class ActuatorIT extends AbstractApiIT {

  @Test
  @DisplayName("D5-6: /actuator/health is UP and shows no details (no components, no database info)")
  void healthWithoutDetails() throws Exception {
    String body = mvc.perform(get("/actuator/health"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"))
        .andExpect(jsonPath("$.components").doesNotExist())
        .andExpect(jsonPath("$.details").doesNotExist())
        .andReturn().getResponse().getContentAsString();
    assertThat(body).doesNotContainIgnoringCase("postgres").doesNotContainIgnoringCase("db");
  }

  @Test
  @DisplayName("D5-6: /actuator/info shows the build version (build-info goal) and the app name")
  void infoShowsBuild() throws Exception {
    mvc.perform(get("/actuator/info"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.build.version").value("0.0.1-SNAPSHOT"))
        .andExpect(jsonPath("$.build.artifact").value("keyloop-service-scheduler"))
        .andExpect(jsonPath("$.app.name").value("keyloop-service-scheduler"));
  }

  @Test
  @DisplayName("T5.3: /actuator/prometheus shows the booking outcome, duration and conflict meters")
  void prometheusShowsBookingMeters() throws Exception {
    fx.technician("Tech 1", fx.generalSkill);
    fx.technician("Tech 2", fx.generalSkill);
    fx.bay("Bay 1", "GENERAL");
    long bay2 = fx.bay("Bay 2", "GENERAL");
    // One forced technician conflict (P-3), so booking.conflict exists too.
    attempts.beforeInsertDo((attempt, technicianId, bayId) -> {
      if (attempt == 1) {
        fx.confirmed(technicianId, bay2, fx.vehicle2, "2027-01-05T09:00:00Z", "2027-01-05T10:00:00Z");
      }
    });
    book(fx.vehicle1, fx.oil, fx.london, "2027-01-05T09:00:00Z").andExpect(status().isCreated());

    String body = mvc.perform(get("/actuator/prometheus"))
        .andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString();

    assertThat(body)
        .containsPattern("booking_outcome_total\\{[^}]*reason=\"none\"[^}]*result=\"confirmed\"[^}]*} [1-9]")
        .containsPattern("booking_duration_seconds_bucket\\{[^}]*result=\"confirmed\"")
        .containsPattern("booking_duration_seconds_count\\{[^}]*result=\"confirmed\"[^}]*} [1-9]")
        .containsPattern("booking_conflict_total\\{[^}]*resource=\"technician\"[^}]*} [1-9]")
        .doesNotContain("booking_retry");
  }
}
