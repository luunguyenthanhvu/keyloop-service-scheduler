package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.jayway.jsonpath.JsonPath;
import java.time.OffsetDateTime;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import vuluu.com.keyloopservicescheduler.booking.support.AbstractApiIT;

/**
 * Flow F1 "Create booking", step by step as drawn in docs/architecture/flows/f1-create-booking.md (plan rule c).
 * Steps F1.2 to F1.6 can each refuse; the refusal paths are covered in AppointmentApiIT, this test walks the
 * success path and names the step in every assertion.
 */
class F1FlowIT extends AbstractApiIT {

  @Test
  @DisplayName("F1: POST books the lowest-id qualified technician and compatible bay, GET returns it")
  void createBookingFlow() throws Exception {
    // Arrange: the override service type, two qualified technicians (one busy), an unqualified one, bays of two types.
    long unqualified = fx.technician("Unqualified", fx.evSkill);
    long busy = fx.technician("Busy", fx.generalSkill);
    long free = fx.technician("Free", fx.generalSkill);
    fx.bay("EV bay", "EV");
    long generalBay = fx.bay("General bay", "GENERAL");
    long otherBay = fx.bay("General bay 2", "GENERAL");
    fx.confirmed(busy, otherBay, fx.vehicle2, "2027-01-05T08:00:00Z", "2027-01-05T10:00:00Z");

    // F1.1 Client sends the request (offset +00:00, desired start Tue 09:00 London).
    MockHttpServletResponse created = book(fx.vehicle1, fx.annual, fx.london, "2027-01-05T09:00:00+00:00")
        .andReturn().getResponse();
    String body = created.getContentAsString();

    // F1.2 Request validated (no 400) and F1.3 references found (no 404): the request reached the booking.
    assertThat(created.getStatus()).as("F1.2/F1.3 request valid, references known -> not 400/404").isEqualTo(201);

    // F1.4 Duration resolved by the server: London override 150 min, not the 120 min default.
    assertThat(OffsetDateTime.parse(JsonPath.read(body, "$.endTime")))
        .as("F1.4 end = start + override duration")
        .isEqualTo(OffsetDateTime.parse("2027-01-05T11:30:00Z"));

    // F1.5 Rules passed (grid, window, opening hours) in local time.
    assertThat((String) JsonPath.read(body, "$.localStartTime")).as("F1.5 local start in dealership zone")
        .isEqualTo("2027-01-05T09:00:00");

    // F1.6 Availability pre-check skipped the unqualified and the busy technician, and the EV bay.
    // F1.7 Lowest id among the remaining candidates.
    assertThat(((Number) JsonPath.read(body, "$.technician.id")).longValue())
        .as("F1.6/F1.7 free qualified technician, not %d (unqualified) or %d (busy)", unqualified, busy)
        .isEqualTo(free);
    assertThat(((Number) JsonPath.read(body, "$.serviceBay.id")).longValue())
        .as("F1.6/F1.7 lowest-id free GENERAL bay").isEqualTo(generalBay);

    // F1.8 Row inserted with the snapshot customer and server-computed end.
    long id = ((Number) JsonPath.read(body, "$.id")).longValue();
    Map<String, Object> row = jdbc.queryForMap(
        "SELECT customer_id, technician_id, service_bay_id, status, "
            + "extract(epoch FROM end_at - start_at)::int AS seconds "
            + "FROM appointment WHERE id = ?", id);
    assertThat(row.get("customer_id")).as("F1.8 customer = vehicle owner (OQ-14)").isEqualTo(fx.owner1);
    assertThat(row.get("technician_id")).as("F1.8 technician persisted").isEqualTo(free);
    assertThat(row.get("service_bay_id")).as("F1.8 bay persisted").isEqualTo(generalBay);
    assertThat(row.get("status")).as("F1.8 status").isEqualTo("CONFIRMED");
    assertThat(row.get("seconds")).as("F1.8 end_at - start_at = 150 min").isEqualTo(150 * 60);

    // F1.9 201 + Location of the new resource.
    assertThat(created.getHeader("Location")).as("F1.9 Location header").endsWith("/api/v1/appointments/" + id);

    // F1.10 GET by id returns the same appointment.
    String fetched = mvc.perform(get("/api/v1/appointments/{id}", id)).andReturn().getResponse().getContentAsString();
    assertThat((Object) JsonPath.read(fetched, "$")).as("F1.10 GET equals the POST body")
        .isEqualTo(JsonPath.read(body, "$"));
  }
}
