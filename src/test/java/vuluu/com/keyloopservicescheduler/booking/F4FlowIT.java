package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static vuluu.com.keyloopservicescheduler.booking.support.BookingFixture.open;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import vuluu.com.keyloopservicescheduler.booking.support.AbstractApiIT;

/**
 * Flow F4 "Day availability", step by step as drawn in docs/architecture/flows/f4-day-availability.md (plan rule c).
 * Edge cases and T4.3 are in AvailabilityApiIT; this test walks one listing and names every step.
 */
class F4FlowIT extends AbstractApiIT {

  @Test
  @DisplayName("F4/T4.2/OQ-7: GET availability lists every bookable start of the local day")
  void dayAvailabilityFlow() throws Exception {
    // Lunch break, override service (150 min), one qualified technician busy 13:00-14:00, an unqualified one.
    fx.openingHours(fx.london, open(2, "08:00", "12:00"), open(2, "13:00", "17:00"));
    long tech = fx.technician("Qualified", fx.generalSkill);
    fx.technician("EV only", fx.evSkill);
    long bay = fx.bay("General bay", "GENERAL");
    fx.confirmed(tech, bay, fx.vehicle2, "2027-01-05T13:00:00Z", "2027-01-05T14:00:00Z");

    // F4.1 Client asks for Tuesday, ANNUAL, vehicle 1.
    MockHttpServletResponse r = availability(fx.london, fx.annual, "2027-01-05", fx.vehicle1)
        .andReturn().getResponse();
    String body = r.getContentAsString();

    // F4.2 Parameters valid (no 400), F4.3 references known (no 404).
    assertThat(r.getStatus()).as("F4.2/F4.3 valid parameters, known references -> 200").isEqualTo(200);
    // F4.3 Duration resolved with the override; zone from the dealership.
    assertThat((Integer) JsonPath.read(body, "$.durationMinutes")).as("F4.3 override 150 min").isEqualTo(150);
    assertThat((String) JsonPath.read(body, "$.timeZone")).as("F4.3 dealership zone").isEqualTo("Europe/London");

    List<String> starts = JsonPath.read(body, "$.startTimes[*].startTime");
    // F4.4 Candidates: a 150-minute job fits 08:00-12:00 only up to 09:30, and 13:00-17:00 only up to 14:30.
    assertThat(starts).as("F4.4 nothing crosses the lunch break or the close")
        .allMatch(s -> s.compareTo("2027-01-05T09:30:00Z") <= 0 || s.compareTo("2027-01-05T13:00:00Z") >= 0)
        .allMatch(s -> s.compareTo("2027-01-05T14:30:00Z") <= 0);
    // F4.5/F4.6 The only qualified technician is busy 13:00-14:00: afternoon starts before 14:00 are gone.
    assertThat(starts).as("F4.5/F4.6 busy technician removes 13:00-13:45, 14:00 back-to-back stays")
        .containsExactly(
            "2027-01-05T08:00:00Z", "2027-01-05T08:15:00Z", "2027-01-05T08:30:00Z", "2027-01-05T08:45:00Z",
            "2027-01-05T09:00:00Z", "2027-01-05T09:15:00Z", "2027-01-05T09:30:00Z",
            "2027-01-05T14:00:00Z", "2027-01-05T14:15:00Z", "2027-01-05T14:30:00Z");

    // F4.7 Every item has UTC and local-with-offset times; the response names the day and the vehicle.
    assertThat((String) JsonPath.read(body, "$.date")).as("F4.7 date").isEqualTo("2027-01-05");
    assertThat(((Number) JsonPath.read(body, "$.vehicleId")).longValue()).as("F4.7 vehicle").isEqualTo(fx.vehicle1);
    assertThat((String) JsonPath.read(body, "$.startTimes[0].endTime")).as("F4.7 end = start + 150 min")
        .isEqualTo("2027-01-05T10:30:00Z");
    assertThat((String) JsonPath.read(body, "$.startTimes[0].localStartTime")).as("F4.7 local time with offset")
        .isEqualTo("2027-01-05T08:00:00Z");
  }
}
