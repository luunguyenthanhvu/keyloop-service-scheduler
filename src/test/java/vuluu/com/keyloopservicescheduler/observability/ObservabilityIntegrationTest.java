package vuluu.com.keyloopservicescheduler.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static vuluu.com.keyloopservicescheduler.support.TestData.nextMondayAt;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import vuluu.com.keyloopservicescheduler.support.AbstractIntegrationTest;
import vuluu.com.keyloopservicescheduler.support.TestData.Workshop;

class ObservabilityIntegrationTest extends AbstractIntegrationTest {

  @Test
  void echoesASafeRequestIdAndReplacesAnUnsafeOne() {
    HttpHeaders safe = new HttpHeaders();
    safe.set(RequestIdFilter.HEADER, "demo-123");
    assertThat(post("/api/v1/appointments", Map.of(), safe).headers().getFirst(RequestIdFilter.HEADER))
        .isEqualTo("demo-123");

    HttpHeaders unsafe = new HttpHeaders();
    unsafe.set(RequestIdFilter.HEADER, "x".repeat(100));
    assertThat(post("/api/v1/appointments", Map.of(), unsafe).headers().getFirst(RequestIdFilter.HEADER))
        .isNotEqualTo("x".repeat(100)).hasSize(36);
  }

  @Test
  void exposesHealthAndBookingMetrics() {
    Workshop w = data.workshop();
    post("/api/v1/appointments", Map.of(
        "dealershipId", w.dealershipId(), "vehicleId", data.vehicle(), "serviceTypeId", w.oilChange(),
        "startTime", nextMondayAt(9, 0).toString()));

    assertThat(get("/actuator/health").get("status")).isEqualTo("UP");
    String prometheus = getText("/actuator/prometheus");
    assertThat(prometheus).contains("booking_outcome_total{").contains("result=\"confirmed\"");
    assertThat(prometheus).contains("booking_duration_seconds");
  }
}
