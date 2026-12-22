package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.sql.Timestamp;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import vuluu.com.keyloopservicescheduler.booking.support.AbstractApiIT;
import vuluu.com.keyloopservicescheduler.booking.support.FixedClockTestConfig;

/**
 * Flow F3 "Cancel", step by step as drawn in docs/architecture/flows/f3-cancel.md (plan rule c). Refusal paths
 * (F3.3 404, F3.4 409, F3.5 422) are in CancelApiIT; this test walks the success path and names every step.
 */
class F3FlowIT extends AbstractApiIT {

  @Test
  @DisplayName("F3/T4.1/OQ-19: POST cancel -> 200 CANCELLED, row updated, GET shows it, the slot books again")
  void cancelFlow() throws Exception {
    long tech = fx.technician("Only technician", fx.generalSkill);
    long bay = fx.bay("Only bay", "GENERAL");
    long id = idOf(book(fx.vehicle1, fx.oil, fx.london, "2027-01-05T09:00:00Z"));

    // F3.1 Client posts the cancel, F3.2 the id parses (no 400).
    MockHttpServletResponse r = cancel(id).andReturn().getResponse();
    String body = r.getContentAsString();

    // F3.3 Row found and locked (no 404); F3.4 not cancelled yet (no 409); F3.5 start in the future (no 422).
    assertThat(r.getStatus()).as("F3.3/F3.4/F3.5 known, CONFIRMED, not started -> not 404/409/422").isEqualTo(200);

    // F3.6 Status and cancelled_at written together.
    Map<String, Object> row = jdbc.queryForMap("SELECT status, cancelled_at FROM appointment WHERE id = ?", id);
    assertThat(row).as("F3.6 CANCELLED with cancelled_at = now")
        .containsEntry("status", "CANCELLED")
        .containsEntry("cancelled_at", Timestamp.from(FixedClockTestConfig.NOW));

    // F3.7 200 body is the appointment with the new status (D4-2).
    assertThat((String) JsonPath.read(body, "$.status")).as("F3.7 status CANCELLED").isEqualTo("CANCELLED");
    assertThat((String) JsonPath.read(body, "$.cancelledAt")).as("F3.7 cancelledAt")
        .isEqualTo("2027-01-04T00:00:00Z");
    assertThat(((Number) JsonPath.read(body, "$.technician.id")).longValue()).as("F3.7 same appointment")
        .isEqualTo(tech);

    // F3.8 GET returns the same state, and the freed start books again through F1.
    String fetched = getAppointment(id).andReturn().getResponse().getContentAsString();
    assertThat((String) JsonPath.read(fetched, "$.status")).as("F3.8 GET shows CANCELLED").isEqualTo("CANCELLED");
    MockHttpServletResponse again = book(fx.vehicle3, fx.oil, fx.london, "2027-01-05T09:00:00Z")
        .andReturn().getResponse();
    assertThat(again.getStatus()).as("F3.8 the slot is free again: 201").isEqualTo(201);
    assertThat(((Number) JsonPath.read(again.getContentAsString(), "$.serviceBay.id")).longValue())
        .as("F3.8 the same bay is reused").isEqualTo(bay);
  }
}
