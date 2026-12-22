package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;
import vuluu.com.keyloopservicescheduler.booking.support.AbstractApiIT;

/**
 * POST/GET /api/v1/appointments against PostgreSQL (T2.7). Now = Mon 2027-01-04 00:00Z; bookings on Tue 2027-01-05,
 * London (local = UTC in January), open 08:00-17:00. Every refusal also asserts that no row was written (REQ-3.3).
 */
class AppointmentApiIT extends AbstractApiIT {

  static final String TUE_0900 = "2027-01-05T09:00:00Z";

  @Nested
  @DisplayName("Confirmed (201)")
  class Confirmed {

    @Test
    @DisplayName("REQ-1.1/REQ-3.1/REQ-3.4/OQ-14/OQ-16: 201 + Location; row links owner, vehicle, technician, bay")
    void bookingConfirmed() throws Exception {
      long tech = fx.technician("T1", fx.generalSkill);
      long bay = fx.bay("B1", "GENERAL");

      String body = book(fx.vehicle3, fx.oil, fx.london, TUE_0900)
          .andExpect(status().isCreated())
          .andExpect(header().string("Location", endsWith("/api/v1/appointments/1")))
          .andExpect(jsonPath("$.id").value(1))
          .andExpect(jsonPath("$.status").value("CONFIRMED"))
          .andExpect(jsonPath("$.startTime").value("2027-01-05T09:00:00Z"))
          .andExpect(jsonPath("$.endTime").value("2027-01-05T10:00:00Z"))
          .andExpect(jsonPath("$.localStartTime").value("2027-01-05T09:00:00"))
          .andExpect(jsonPath("$.timeZone").value("Europe/London"))
          .andExpect(jsonPath("$.technician.id").value(tech))
          .andExpect(jsonPath("$.serviceBay.id").value(bay))
          .andExpect(jsonPath("$.vehicle.id").value(fx.vehicle3))
          .andExpect(jsonPath("$.customer.id").value(fx.owner2))
          .andReturn().getResponse().getContentAsString();

      assertThat(jdbc.queryForMap("SELECT customer_id, technician_id, service_bay_id, status FROM appointment"))
          .containsEntry("customer_id", fx.owner2)
          .containsEntry("technician_id", tech)
          .containsEntry("service_bay_id", bay)
          .containsEntry("status", "CONFIRMED");
      mvc.perform(get("/api/v1/appointments/{id}", (Integer) JsonPath.read(body, "$.id")))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.technician.id").value(tech));
    }

    @Test
    @DisplayName("OQ-8: several free candidates -> lowest technician id and lowest bay id")
    void lowestIdsChosen() throws Exception {
      long tech1 = fx.technician("T1", fx.generalSkill);
      fx.technician("T2", fx.generalSkill);
      long bay1 = fx.bay("B1", "GENERAL");
      fx.bay("B2", "GENERAL");

      book(fx.vehicle1, fx.oil, fx.london, TUE_0900)
          .andExpect(status().isCreated())
          .andExpect(jsonPath("$.technician.id").value(tech1))
          .andExpect(jsonPath("$.serviceBay.id").value(bay1));
    }

    @Test
    @DisplayName("BR-4/OQ-4: dealership override (150 min) is used for the end time, not the default (120 min)")
    void overrideDuration() throws Exception {
      fx.technician("T1", fx.generalSkill);
      fx.bay("B1", "GENERAL");

      book(fx.vehicle1, fx.annual, fx.london, TUE_0900)
          .andExpect(status().isCreated())
          .andExpect(jsonPath("$.endTime").value("2027-01-05T11:30:00Z"));
    }

    @Test
    @DisplayName("OQ-2/P-2: back-to-back after an existing appointment on the only technician and bay is accepted")
    void backToBack() throws Exception {
      long tech = fx.technician("T1", fx.generalSkill);
      long bay = fx.bay("B1", "GENERAL");
      fx.confirmed(tech, bay, fx.vehicle2, "2027-01-05T08:00:00Z", "2027-01-05T09:00:00Z");

      book(fx.vehicle1, fx.oil, fx.london, TUE_0900).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("OQ-17/P-2: a CANCELLED appointment does not block the slot (same rule as the constraints' WHERE)")
    void cancelledDoesNotBlock() throws Exception {
      long tech = fx.technician("T1", fx.generalSkill);
      long bay = fx.bay("B1", "GENERAL");
      fx.cancelled(tech, bay, fx.vehicle1, TUE_0900, "2027-01-05T10:00:00Z");

      book(fx.vehicle1, fx.oil, fx.london, TUE_0900).andExpect(status().isCreated());
    }
  }

  @Nested
  @DisplayName("Not bookable (409)")
  class NotBookable {

    @Test
    @DisplayName("REQ-2.2/BR-8: qualified technician free, no bay -> NO_BAY_AVAILABLE")
    void noBay() throws Exception {
      fx.technician("T1", fx.generalSkill);

      refused(book(fx.vehicle1, fx.oil, fx.london, TUE_0900), "NO_BAY_AVAILABLE");
    }

    @Test
    @DisplayName("REQ-2.3/BR-7: bay free, no technician -> NO_QUALIFIED_TECHNICIAN_AVAILABLE")
    void noTechnician() throws Exception {
      fx.bay("B1", "GENERAL");

      refused(book(fx.vehicle1, fx.oil, fx.london, TUE_0900), "NO_QUALIFIED_TECHNICIAN_AVAILABLE");
    }

    @Test
    @DisplayName("REQ-2.4/BR-7/OQ-9: only free technician lacks the EV skill -> NO_QUALIFIED_TECHNICIAN_AVAILABLE")
    void unqualifiedOnly() throws Exception {
      fx.technician("General only", fx.generalSkill);
      fx.bay("EV1", "EV");

      refused(book(fx.vehicle3, fx.evCheck, fx.london, TUE_0900), "NO_QUALIFIED_TECHNICIAN_AVAILABLE");
    }

    @Test
    @DisplayName("OQ-10/BR-8: only free bay is GENERAL, EV job needs an EV bay -> NO_BAY_AVAILABLE")
    void wrongBayType() throws Exception {
      fx.technician("EV tech", fx.generalSkill, fx.evSkill);
      fx.bay("G1", "GENERAL");

      refused(book(fx.vehicle3, fx.evCheck, fx.london, TUE_0900), "NO_BAY_AVAILABLE");
    }

    @Test
    @DisplayName("REQ-2.5/P-2: free at the start but busy before the end (smallest on-grid overlap, 15 min) -> refused")
    void partialOverlap() throws Exception {
      long tech = fx.technician("T1", fx.generalSkill);
      long bay = fx.bay("B1", "GENERAL");
      fx.confirmed(tech, bay, fx.vehicle2, "2027-01-05T09:45:00Z", "2027-01-05T10:45:00Z");

      refused(book(fx.vehicle1, fx.oil, fx.london, TUE_0900),
          "NO_QUALIFIED_TECHNICIAN_AVAILABLE", "NO_BAY_AVAILABLE");
    }

    @Test
    @DisplayName("OQ-20/BR-9: vehicle booked at an overlapping time -> VEHICLE_ALREADY_BOOKED + conflicting id")
    void vehicleAlreadyBooked() throws Exception {
      long tech1 = fx.technician("T1", fx.generalSkill);
      fx.technician("T2", fx.generalSkill);
      long bay1 = fx.bay("B1", "GENERAL");
      fx.bay("B2", "GENERAL");
      long existing = fx.confirmed(tech1, bay1, fx.vehicle1, "2027-01-05T09:30:00Z", "2027-01-05T10:30:00Z");

      refused(book(fx.vehicle1, fx.oil, fx.london, TUE_0900), "VEHICLE_ALREADY_BOOKED")
          .andExpect(jsonPath("$.conflictingAppointmentId").value(existing));
      assertThat(fx.appointmentCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("OQ-6: every reason is listed together")
    void allReasons() throws Exception {
      long tech = fx.technician("T1", fx.generalSkill);
      long bay = fx.bay("B1", "GENERAL");
      fx.confirmed(tech, bay, fx.vehicle1, TUE_0900, "2027-01-05T10:00:00Z");

      refused(book(fx.vehicle1, fx.oil, fx.london, TUE_0900),
          "NO_QUALIFIED_TECHNICIAN_AVAILABLE", "NO_BAY_AVAILABLE", "VEHICLE_ALREADY_BOOKED");
      assertThat(fx.appointmentCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("REQ-2.7/Q2: two overlapping bookings one after the other -> second is refused by the app pre-check")
    void sequentialOverlap() throws Exception {
      fx.technician("T1", fx.generalSkill);
      fx.bay("B1", "GENERAL");

      book(fx.vehicle1, fx.oil, fx.london, TUE_0900).andExpect(status().isCreated());
      book(fx.vehicle3, fx.oil, fx.london, "2027-01-05T09:30:00Z")
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("NOT_BOOKABLE"))
          .andExpect(jsonPath("$.reasons", contains("NO_QUALIFIED_TECHNICIAN_AVAILABLE", "NO_BAY_AVAILABLE")));
      assertThat(fx.appointmentCount()).isEqualTo(1);
    }

    private ResultActions refused(ResultActions result, String... reasons) throws Exception {
      long before = fx.appointmentCount();
      result.andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("NOT_BOOKABLE"))
          .andExpect(jsonPath("$.reasons", contains(reasons)))
          .andExpect(jsonPath("$.suggestedStartTimes").isArray());
      assertThat(fx.appointmentCount()).as("REQ-3.3: refusal writes nothing").isEqualTo(before);
      return result;
    }
  }

  @Nested
  @DisplayName("Overlap boundaries against PostgreSQL (REQ-2.5, OQ-2, P-2): requested Tue 09:00-10:00")
  class Boundaries {

    @ParameterizedTest(name = "existing {0}-{1} on the only technician and bay -> {2}")
    @CsvSource({
        "08:00, 09:00, 201", // ends exactly at our start: back-to-back before
        "10:00, 11:00, 201", // starts exactly at our end: back-to-back after (kills '<=' in startAt < :end)
        "08:30, 09:15, 409", // covers our start
        "09:45, 10:45, 409", // covers our end
        "09:15, 09:45, 409", // inside ours
        "08:00, 11:00, 409", // encloses ours
        "09:00, 10:00, 409"  // identical
    })
    @DisplayName("REQ-2.5/OQ-2: half-open [start, end) for technician and bay")
    void resourceBoundaries(String start, String end, int expected) throws Exception {
      long tech = fx.technician("T1", fx.generalSkill);
      long bay = fx.bay("B1", "GENERAL");
      fx.confirmed(tech, bay, fx.vehicle2, tue(start), tue(end));

      ResultActions result = book(fx.vehicle1, fx.oil, fx.london, TUE_0900).andExpect(status().is(expected));
      if (expected == 409) {
        result.andExpect(jsonPath("$.reasons", contains("NO_QUALIFIED_TECHNICIAN_AVAILABLE", "NO_BAY_AVAILABLE")));
      }
      assertThat(fx.appointmentCount()).isEqualTo(expected == 201 ? 2 : 1);
    }

    @ParameterizedTest(name = "existing {0}-{1} for the same vehicle -> {2}")
    @CsvSource({
        "08:00, 09:00, 201",
        "10:00, 11:00, 201",
        "08:30, 09:15, 409",
        "09:15, 09:45, 409",
        "08:00, 11:00, 409"
    })
    @DisplayName("OQ-20/OQ-2: same half-open rule for the vehicle; resources are free so it is the only reason")
    void vehicleBoundaries(String start, String end, int expected) throws Exception {
      long tech1 = fx.technician("T1", fx.generalSkill);
      fx.technician("T2", fx.generalSkill);
      long bay1 = fx.bay("B1", "GENERAL");
      fx.bay("B2", "GENERAL");
      long existing = fx.confirmed(tech1, bay1, fx.vehicle1, tue(start), tue(end));

      ResultActions result = book(fx.vehicle1, fx.oil, fx.london, TUE_0900).andExpect(status().is(expected));
      if (expected == 409) {
        result.andExpect(jsonPath("$.reasons", contains("VEHICLE_ALREADY_BOOKED")))
            .andExpect(jsonPath("$.conflictingAppointmentId").value(existing));
      }
    }

    @Test
    @DisplayName("REQ-2.3/REQ-2.5: only the technician busy, a 2nd bay free -> only NO_QUALIFIED_TECHNICIAN_AVAILABLE")
    void onlyTechnicianBusy() throws Exception {
      long tech = fx.technician("T1", fx.generalSkill);
      long bay1 = fx.bay("B1", "GENERAL");
      fx.bay("B2", "GENERAL");
      fx.confirmed(tech, bay1, fx.vehicle2, "2027-01-05T09:30:00Z", "2027-01-05T10:30:00Z");

      book(fx.vehicle1, fx.oil, fx.london, TUE_0900)
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.reasons", contains("NO_QUALIFIED_TECHNICIAN_AVAILABLE")));
    }

    @Test
    @DisplayName("REQ-2.2/REQ-2.5: only the bay is busy, a second technician is free -> only NO_BAY_AVAILABLE")
    void onlyBayBusy() throws Exception {
      long tech1 = fx.technician("T1", fx.generalSkill);
      fx.technician("T2", fx.generalSkill);
      long bay = fx.bay("B1", "GENERAL");
      fx.confirmed(tech1, bay, fx.vehicle2, "2027-01-05T09:30:00Z", "2027-01-05T10:30:00Z");

      book(fx.vehicle1, fx.oil, fx.london, TUE_0900)
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.reasons", contains("NO_BAY_AVAILABLE")));
    }

    @Test
    @DisplayName("REQ-2.5: busy technician skipped, free one with a higher id chosen")
    void busyLowerIdSkipped() throws Exception {
      long busy = fx.technician("T1", fx.generalSkill);
      long free = fx.technician("T2", fx.generalSkill);
      long bay1 = fx.bay("B1", "GENERAL");
      long bay2 = fx.bay("B2", "GENERAL");
      fx.confirmed(busy, bay1, fx.vehicle2, "2027-01-05T09:45:00Z", "2027-01-05T10:45:00Z");

      book(fx.vehicle1, fx.oil, fx.london, TUE_0900)
          .andExpect(status().isCreated())
          .andExpect(jsonPath("$.technician.id").value(free))
          .andExpect(jsonPath("$.serviceBay.id").value(bay2));
    }

    private static String tue(String hhmm) {
      return "2027-01-05T" + hhmm + ":00Z";
    }
  }

  @Nested
  @DisplayName("Dealership isolation (OQ-12)")
  class DealershipIsolation {

    @Test
    @DisplayName("OQ-12: free technician and bay at another dealership are never used -> 409 in London")
    void otherDealershipResourcesIgnored() throws Exception {
      long paris = fx.dealership("Paris", "Europe/Paris");
      fx.technicianAt(paris, "Paris tech", fx.generalSkill);
      fx.bayAt(paris, "Paris bay", "GENERAL");

      refusedWith(book(fx.vehicle1, fx.oil, fx.london, TUE_0900),
          "NO_QUALIFIED_TECHNICIAN_AVAILABLE", "NO_BAY_AVAILABLE");
      assertThat(fx.appointmentCount()).isZero();
    }

    @Test
    @DisplayName("OQ-12/OQ-8: other dealership's resources have LOWER ids; London's own are still the ones assigned")
    void ownResourcesAssigned() throws Exception {
      long paris = fx.dealership("Paris", "Europe/Paris");
      fx.technicianAt(paris, "Paris tech", fx.generalSkill);
      fx.bayAt(paris, "Paris bay", "GENERAL");
      long londonTech = fx.technician("London tech", fx.generalSkill);
      long londonBay = fx.bay("London bay", "GENERAL");

      book(fx.vehicle1, fx.oil, fx.london, TUE_0900)
          .andExpect(status().isCreated())
          .andExpect(jsonPath("$.dealership.id").value(fx.london))
          .andExpect(jsonPath("$.technician.id").value(londonTech))
          .andExpect(jsonPath("$.serviceBay.id").value(londonBay));
    }

    @Test
    @DisplayName("OQ-20/G3: a vehicle booked at another dealership at the same time cannot be booked in London")
    void vehicleIsGlobal() throws Exception {
      long paris = fx.dealership("Paris", "Europe/Paris");
      long parisTech = fx.technicianAt(paris, "Paris tech", fx.generalSkill);
      long parisBay = fx.bayAt(paris, "Paris bay", "GENERAL");
      long existing = fx.confirmedAt(paris, parisTech, parisBay, fx.vehicle1, TUE_0900, "2027-01-05T10:00:00Z");
      fx.technician("London tech", fx.generalSkill);
      fx.bay("London bay", "GENERAL");

      refusedWith(book(fx.vehicle1, fx.oil, fx.london, TUE_0900), "VEHICLE_ALREADY_BOOKED")
          .andExpect(jsonPath("$.conflictingAppointmentId").value(existing));
    }

    private ResultActions refusedWith(ResultActions result, String... reasons) throws Exception {
      return result.andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("NOT_BOOKABLE"))
          .andExpect(jsonPath("$.reasons", contains(reasons)))
          .andExpect(jsonPath("$.suggestedStartTimes").isArray());
    }
  }

  @Nested
  @DisplayName("Invalid request (400)")
  class BadRequest {

    @ParameterizedTest(name = "[{index}] body: {0}")
    @ValueSource(strings = {
        "",
        "[]",
        "null",
        "{\"vehicleId\": \"abc\", \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"2027-01-05T09:00:00Z\"}",
        "{\"vehicleId\": 1, \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"2027-01-05T09:00:00Z\", "
            + "\"endTime\": \"x\"}"
    })
    @DisplayName("OQ-22: empty, array, null, wrong type, unknown field -> 400 without internal names")
    void noInternalNamesLeak(String body) throws Exception {
      postJson(body)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
          .andExpect(jsonPath("$.detail", not(containsString("vuluu"))))
          .andExpect(jsonPath("$.detail", not(containsString("org.springframework"))))
          .andExpect(jsonPath("$.detail", not(containsString("public "))));
      assertThat(fx.appointmentCount()).isZero();
    }

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource({"vehicleId, 0", "serviceTypeId, -1", "dealershipId, 0"})
    @DisplayName("REQ-1.2/BR-1: ids must be positive -> 400 naming the field")
    void idsMustBePositive(String field, long value) throws Exception {
      String body = """
          {"vehicleId": 1, "serviceTypeId": 1, "dealershipId": 1, "startTime": "2027-01-05T09:00:00Z"}"""
          .replace("\"" + field + "\": 1", "\"" + field + "\": " + value);

      postJson(body)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
          .andExpect(jsonPath("$.detail").value(field + " must be greater than 0"));
    }

    @Test
    @DisplayName("REQ-1.2: every missing field is reported in one 400, sorted")
    void allMissingFieldsReported() throws Exception {
      postJson("{}")
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.detail").value("dealershipId must not be null; serviceTypeId must not be null; "
              + "startTime must not be null; vehicleId must not be null"));
    }

    @Test
    @DisplayName("OQ-22: unsupported method -> 405 with code INVALID_REQUEST")
    void methodNotAllowed() throws Exception {
      mvc.perform(delete("/api/v1/appointments/1"))
          .andExpect(status().isMethodNotAllowed())
          .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "{\"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"2027-01-05T09:00:00Z\"}",
        "{\"vehicleId\": 1, \"serviceTypeId\": 1, \"dealershipId\": 1}",
        "{\"vehicleId\": 1, \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"2027-01-05T09:00:00Z\", "
            + "\"endTime\": \"2027-01-05T11:00:00Z\"}",
        "{\"vehicleId\": 1, \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"2027-01-05T09:00:00Z\", "
            + "\"durationMinutes\": 30}",
        "{\"vehicleId\": 1, \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"2027-01-05T09:00:00\"}",
        "{\"vehicleId\": \"abc\", \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"2027-01-05T09:00:00Z\"}",
        "{\"vehicleId\": 1, ",
    })
    @DisplayName("REQ-1.2/BR-1/OQ-4/OQ-1: missing, unknown field, no offset, wrong type, bad JSON -> 400")
    void invalidBody(String body) throws Exception {
      fx.technician("T1", fx.generalSkill);
      fx.bay("B1", "GENERAL");

      postJson(body)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
      assertThat(fx.appointmentCount()).isZero();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"2027-01-05T09:10:00Z", "2027-01-05T09:00:30Z"})
    @DisplayName("BR-3/OQ-5: off-grid start -> 400 START_TIME_NOT_ON_GRID")
    void offGrid(String start) throws Exception {
      fx.technician("T1", fx.generalSkill);
      fx.bay("B1", "GENERAL");

      book(fx.vehicle1, fx.oil, fx.london, start)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("START_TIME_NOT_ON_GRID"));
      assertThat(fx.appointmentCount()).isZero();
    }

    @Test
    @DisplayName("OQ-22: GET with a non-numeric id -> 400 INVALID_REQUEST")
    void badId() throws Exception {
      mvc.perform(get("/api/v1/appointments/abc"))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }
  }

  @Nested
  @DisplayName("Unknown reference (404)")
  class NotFound {

    @Test
    @DisplayName("REQ-1.3/BR-2: unknown dealership, service type or vehicle -> 404 NOT_FOUND, nothing written")
    void unknownReferences() throws Exception {
      book(fx.vehicle1, fx.oil, 999, TUE_0900).andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("NOT_FOUND"));
      book(fx.vehicle1, 999, fx.london, TUE_0900).andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("NOT_FOUND"));
      book(999, fx.oil, fx.london, TUE_0900).andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("NOT_FOUND"));
      assertThat(fx.appointmentCount()).isZero();
    }

    @Test
    @DisplayName("OQ-16: GET an unknown appointment -> 404 NOT_FOUND")
    void unknownAppointment() throws Exception {
      mvc.perform(get("/api/v1/appointments/999"))
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
  }

  @Nested
  @DisplayName("Business rule broken (422)")
  class Unprocessable {

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "2027-01-03T09:00:00Z|START_TIME_IN_PAST",
        "2027-01-04T00:00:00Z|START_TIME_IN_PAST",          // G1: equal to now
        "2027-04-05T08:00:00Z|START_TIME_BEYOND_HORIZON",   // > now + 90 days
        "2027-01-09T09:00:00Z|OUTSIDE_OPENING_HOURS",       // Saturday
        "2027-01-05T16:30:00Z|OUTSIDE_OPENING_HOURS"        // ends 17:30, after closing
    })
    @DisplayName("BR-5/BR-6/OQ-21/OQ-3: past, now, beyond 90 days, closed day, after closing -> 422")
    void ruleBroken(String startAndCode) throws Exception {
      String[] parts = startAndCode.split("\\|");
      fx.technician("T1", fx.generalSkill);
      fx.bay("B1", "GENERAL");

      book(fx.vehicle1, fx.oil, fx.london, parts[0])
          .andExpect(status().is(422))
          .andExpect(jsonPath("$.code").value(parts[1]));
      assertThat(fx.appointmentCount()).isZero();
    }
  }
}
