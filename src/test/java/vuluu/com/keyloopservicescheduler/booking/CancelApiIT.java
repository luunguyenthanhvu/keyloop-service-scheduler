package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.sql.Timestamp;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import vuluu.com.keyloopservicescheduler.booking.support.AbstractApiIT;
import vuluu.com.keyloopservicescheduler.booking.support.FixedClockTestConfig;

/**
 * Cancel (T4.1, OQ-19, D4-1, D4-2) through the API on PostgreSQL 16. Fixed clock: now = 2027-01-04T00:00Z
 * (FixedClockTestConfig). The parallel-cancel test is in CancelConcurrencyIT; the flow walk is F3FlowIT.
 */
class CancelApiIT extends AbstractApiIT {

  static final String TUE_0900 = "2027-01-05T09:00:00Z";
  static final String NOW = "2027-01-04T00:00:00Z";

  long tech;
  long bay;

  @BeforeEach
  void oneTechnicianOneBay() {
    tech = fx.technician("Only technician", fx.generalSkill);
    bay = fx.bay("Only bay", "GENERAL");
  }

  @Test
  @DisplayName("T4.1/OQ-19/D4-2: CONFIRMED -> 200 CANCELLED with cancelledAt = now; the row is CANCELLED")
  void happyPath() throws Exception {
    long id = idOf(book(fx.vehicle1, fx.oil, fx.london, TUE_0900));

    cancel(id)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id))
        .andExpect(jsonPath("$.status").value("CANCELLED"))
        .andExpect(jsonPath("$.cancelledAt").value(NOW))
        .andExpect(jsonPath("$.startTime").value(TUE_0900));

    assertThat(jdbc.queryForMap("SELECT status, cancelled_at FROM appointment WHERE id = ?", id))
        .containsEntry("status", "CANCELLED")
        .containsEntry("cancelled_at", Timestamp.from(FixedClockTestConfig.NOW));
  }

  @Test
  @DisplayName("T4.1/OQ-19: cancelling twice -> 409 APPOINTMENT_ALREADY_CANCELLED, no reasons or suggestions")
  void twice() throws Exception {
    long id = idOf(book(fx.vehicle1, fx.oil, fx.london, TUE_0900));
    cancel(id).andExpect(status().isOk());

    cancel(id)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("APPOINTMENT_ALREADY_CANCELLED"))
        .andExpect(jsonPath("$.detail").value("Appointment " + id + " is already cancelled"))
        .andExpect(jsonPath("$.reasons").doesNotExist())
        .andExpect(jsonPath("$.suggestedStartTimes").doesNotExist());
  }

  @Test
  @DisplayName("T4.1/OQ-19/OQ-21: start equal to now (fixed clock at start) -> 422 APPOINTMENT_ALREADY_STARTED")
  void startsNow() throws Exception {
    long id = fx.confirmed(tech, bay, fx.vehicle1, NOW, "2027-01-04T01:00:00Z");

    cancel(id)
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("APPOINTMENT_ALREADY_STARTED"))
        .andExpect(jsonPath("$.suggestedStartTimes").doesNotExist());
    assertThat(fx.statusOf(id)).as("nothing written").isEqualTo("CONFIRMED");
  }

  @Test
  @DisplayName("T4.1/OQ-19/OQ-21: a booking made through the API, clock moved to one second before its start -> 200; "
      + "to its start -> 422")
  void startedByTheClock() throws Exception {
    long early = idOf(book(fx.vehicle1, fx.oil, fx.london, TUE_0900));
    long late = idOf(book(fx.vehicle3, fx.oil, fx.london, "2027-01-05T10:00:00Z"));

    clock.set("2027-01-05T08:59:59Z");
    cancel(early).andExpect(status().isOk());

    clock.set("2027-01-05T10:00:00Z");
    cancel(late)
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("APPOINTMENT_ALREADY_STARTED"))
        .andExpect(jsonPath("$.detail").value("Appointment " + late + " has already started (start 2027-01-05T10:00:00Z)"));
    assertThat(fx.statusOf(late)).isEqualTo("CONFIRMED");
  }

  @Test
  @DisplayName("D4-2/OQ-1: cancelledAt in the 200 body equals the stored value read back by GET (microseconds), "
      + "even when now has nanoseconds")
  void cancelledAtMatchesGet() throws Exception {
    long id = idOf(book(fx.vehicle1, fx.oil, fx.london, TUE_0900));
    clock.set("2027-01-04T06:30:00.123456789Z");

    String cancelled = cancel(id).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    String fetched = getAppointment(id).andReturn().getResponse().getContentAsString();

    assertThat((String) JsonPath.read(cancelled, "$.cancelledAt")).isEqualTo("2027-01-04T06:30:00.123456Z")
        .isEqualTo(JsonPath.read(fetched, "$.cancelledAt"));
  }

  @Test
  @DisplayName("T4.1/OQ-19: start before now (appointment under way) -> 422 APPOINTMENT_ALREADY_STARTED")
  void alreadyStarted() throws Exception {
    long id = fx.confirmed(tech, bay, fx.vehicle1, "2027-01-03T23:30:00Z", "2027-01-04T00:30:00Z");

    cancel(id)
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("APPOINTMENT_ALREADY_STARTED"));
    assertThat(fx.statusOf(id)).isEqualTo("CONFIRMED");
  }

  @Test
  @DisplayName("D4-1: cancelled AND started -> 409 APPOINTMENT_ALREADY_CANCELLED (CANCELLED is final, checked first)")
  void cancelledAndStarted() throws Exception {
    long id = fx.cancelled(tech, bay, fx.vehicle1, "2027-01-03T10:00:00Z", "2027-01-03T11:00:00Z");

    cancel(id)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("APPOINTMENT_ALREADY_CANCELLED"));
  }

  @Test
  @DisplayName("T4.1/OQ-19/REQ-1.3: unknown id -> 404 NOT_FOUND")
  void unknown() throws Exception {
    cancel(999_999)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"))
        .andExpect(jsonPath("$.detail").value("Appointment 999999 does not exist"));
  }

  @Test
  @DisplayName("T4.1/OQ-19/OQ-17: after cancelling, the same slot can be booked again through the API")
  void slotBookableAgain() throws Exception {
    long first = idOf(book(fx.vehicle1, fx.oil, fx.london, TUE_0900));
    book(fx.vehicle3, fx.oil, fx.london, TUE_0900).andExpect(status().isConflict());

    cancel(first).andExpect(status().isOk());

    book(fx.vehicle3, fx.oil, fx.london, TUE_0900)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.technician.id").value(tech))
        .andExpect(jsonPath("$.serviceBay.id").value(bay));
  }

  @Test
  @DisplayName("T4.1/D4-2/OQ-16: GET after cancel shows status CANCELLED and cancelledAt")
  void getAfterCancel() throws Exception {
    long id = idOf(book(fx.vehicle1, fx.oil, fx.london, TUE_0900));
    getAppointment(id).andExpect(jsonPath("$.cancelledAt").isEmpty());

    cancel(id).andExpect(status().isOk());

    getAppointment(id)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CANCELLED"))
        .andExpect(jsonPath("$.cancelledAt").value(NOW));
  }

  @Test
  @DisplayName("OQ-22: a non-numeric id -> 400 INVALID_REQUEST")
  void invalidId() throws Exception {
    mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
            .post("/api/v1/appointments/abc/cancel"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
  }
}
