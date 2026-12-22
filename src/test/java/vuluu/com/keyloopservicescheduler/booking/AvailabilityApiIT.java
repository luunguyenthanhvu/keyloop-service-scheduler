package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vuluu.com.keyloopservicescheduler.booking.support.BookingFixture.open;

import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import vuluu.com.keyloopservicescheduler.booking.support.AbstractApiIT;
import vuluu.com.keyloopservicescheduler.booking.support.BookingFixture;

/**
 * Day availability (T4.2, T4.3, OQ-7, D4-3, D4-4) through the API on PostgreSQL 16. Fixed clock: now = Monday
 * 2027-01-04T00:00Z; London is UTC in January, Mon-Fri 08:00-17:00 unless a test changes the hours. Engine details
 * without a database (DST fall back, today before now, horizon) are in SlotFinderTest.
 */
class AvailabilityApiIT extends AbstractApiIT {

  static final String TUE = "2027-01-05";

  static List<String> tue(String... hhmm) {
    return java.util.Arrays.stream(hhmm).map(t -> TUE + "T" + t + ":00Z").toList();
  }

  @Nested
  @DisplayName("T4.2/D4-4: response and edge cases")
  class Shape {

    @Test
    @DisplayName("T4.2/D4-4/OQ-1/D4-7: date, timeZone, durationMinutes and UTC + local-with-offset times")
    void shape() throws Exception {
      fx.technician("Tech", fx.generalSkill);
      fx.bay("Bay", "GENERAL");

      availability(fx.london, fx.oil, TUE, null)
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.dealershipId").value(fx.london))
          .andExpect(jsonPath("$.serviceTypeId").value(fx.oil))
          .andExpect(jsonPath("$.vehicleId").isEmpty())
          .andExpect(jsonPath("$.date").value(TUE))
          .andExpect(jsonPath("$.timeZone").value("Europe/London"))
          .andExpect(jsonPath("$.durationMinutes").value(60))
          .andExpect(jsonPath("$.startTimes.length()").value(33))
          .andExpect(jsonPath("$.startTimes[0].startTime").value("2027-01-05T08:00:00Z"))
          .andExpect(jsonPath("$.startTimes[0].endTime").value("2027-01-05T09:00:00Z"))
          .andExpect(jsonPath("$.startTimes[0].localStartTime").value("2027-01-05T08:00:00Z"))
          .andExpect(jsonPath("$.startTimes[32].startTime").value("2027-01-05T16:00:00Z"));
    }

    @Test
    @DisplayName("OQ-3/T4.2: lunch break 12:00-13:00 -> no start whose appointment crosses the break")
    void lunchBreak() throws Exception {
      fx.technician("Tech", fx.generalSkill);
      fx.bay("Bay", "GENERAL");
      fx.openingHours(fx.london, open(2, "08:00", "12:00"), open(2, "13:00", "17:00"));

      List<String> starts = listedStarts(fx.london, fx.oil, TUE, null);

      assertThat(starts).hasSize(26).contains(tue("11:00", "13:00").toArray(String[]::new))
          .doesNotContainAnyElementsOf(tue("11:15", "11:30", "11:45", "12:00", "12:15", "12:30", "12:45"));
    }

    @Test
    @DisplayName("OQ-4/T4.2: the London override (150 min) moves the last start to 14:30; default service ends 16:00")
    void durationOverride() throws Exception {
      fx.technician("Tech", fx.generalSkill);
      fx.bay("Bay", "GENERAL");

      availability(fx.london, fx.annual, TUE, null)
          .andExpect(jsonPath("$.durationMinutes").value(150))
          .andExpect(jsonPath("$.startTimes[-1].startTime").value("2027-01-05T14:30:00Z"))
          .andExpect(jsonPath("$.startTimes[-1].endTime").value("2027-01-05T17:00:00Z"));
      availability(fx.london, fx.oil, TUE, null)
          .andExpect(jsonPath("$.startTimes[-1].startTime").value("2027-01-05T16:00:00Z"));
    }

    @Test
    @DisplayName("OQ-3/D4-4: a closed day (Saturday) -> 200 []")
    void closedDay() throws Exception {
      fx.technician("Tech", fx.generalSkill);
      fx.bay("Bay", "GENERAL");

      availability(fx.london, fx.oil, "2027-01-09", null)
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.startTimes").isEmpty());
    }

    @Test
    @DisplayName("OQ-21/D4-4: a date in the past or beyond the 90-day horizon -> 200 []")
    void pastAndBeyondHorizon() throws Exception {
      fx.technician("Tech", fx.generalSkill);
      fx.bay("Bay", "GENERAL");

      assertThat(listedStarts(fx.london, fx.oil, "2027-01-01", null)).as("past Friday").isEmpty();
      assertThat(listedStarts(fx.london, fx.oil, "2027-04-05", null)).as("Monday after now + 90 days").isEmpty();
      assertThat(listedStarts(fx.london, fx.oil, "2027-04-02", null)).as("last Friday inside the window")
          .isNotEmpty();
    }

    @Test
    @DisplayName("OQ-1/OQ-5/T4.2: London on the DST change day 2027-03-28: local grid, no 01:xx, no duplicate, "
        + "and a start after the gap books")
    void dstChangeDay() throws Exception {
      fx.technician("Tech", fx.generalSkill);
      fx.bay("Bay", "GENERAL");
      fx.openingHours(fx.london, open(7, "00:00", "04:00"));

      String body = availability(fx.london, fx.oil, "2027-03-28", null)
          .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
      List<String> local = JsonPath.read(body, "$.startTimes[*].localStartTime");
      List<String> utc = JsonPath.read(body, "$.startTimes[*].startTime");

      assertThat(local).containsExactly(
          "2027-03-28T00:00:00Z", "2027-03-28T00:15:00Z", "2027-03-28T00:30:00Z", "2027-03-28T00:45:00Z",
          "2027-03-28T02:00:00+01:00", "2027-03-28T02:15:00+01:00", "2027-03-28T02:30:00+01:00",
          "2027-03-28T02:45:00+01:00", "2027-03-28T03:00:00+01:00");
      assertThat(utc).doesNotHaveDuplicates().hasSize(9);
      book(fx.vehicle1, fx.oil, fx.london, "2027-03-28T02:00:00+01:00").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("T4.2/OQ-2: the only technician busy 10:00-11:00 removes exactly the overlapping starts; "
        + "back-to-back 09:00 and 11:00 stay")
    void busyTechnician() throws Exception {
      long tech = fx.technician("Tech", fx.generalSkill);
      fx.bay("Bay 1", "GENERAL");
      long bay2 = fx.bay("Bay 2", "GENERAL");
      fx.confirmed(tech, bay2, fx.vehicle2, "2027-01-05T10:00:00Z", "2027-01-05T11:00:00Z");

      List<String> starts = listedStarts(fx.london, fx.oil, TUE, null);

      assertThat(starts).contains(tue("09:00", "11:00").toArray(String[]::new))
          .doesNotContainAnyElementsOf(tue("09:15", "09:30", "09:45", "10:00", "10:15", "10:30", "10:45"))
          .hasSize(33 - 7);
    }

    @Test
    @DisplayName("T4.2/OQ-2: the only bay busy 10:00-11:00 removes exactly the overlapping starts")
    void busyBay() throws Exception {
      fx.technician("Tech 1", fx.generalSkill);
      long tech2 = fx.technician("Tech 2", fx.generalSkill);
      long bay = fx.bay("Bay", "GENERAL");
      fx.confirmed(tech2, bay, fx.vehicle2, "2027-01-05T10:00:00Z", "2027-01-05T11:00:00Z");

      assertThat(listedStarts(fx.london, fx.oil, TUE, null))
          .contains(tue("09:00", "11:00").toArray(String[]::new))
          .doesNotContainAnyElementsOf(tue("09:15", "09:30", "09:45", "10:00", "10:15", "10:30", "10:45"))
          .hasSize(33 - 7);
    }

    @Test
    @DisplayName("BR-7/OQ-9: a technician without the required skill never counts")
    void wrongSkill() throws Exception {
      fx.technician("EV only", fx.evSkill);
      fx.bay("General bay", "GENERAL");

      assertThat(listedStarts(fx.london, fx.oil, TUE, null)).isEmpty();
    }

    @Test
    @DisplayName("BR-8/OQ-10: a bay of the wrong type never counts")
    void wrongBayType() throws Exception {
      fx.technician("General tech", fx.generalSkill);
      fx.bay("EV bay", "EV");

      assertThat(listedStarts(fx.london, fx.oil, TUE, null)).isEmpty();
    }

    @Test
    @DisplayName("BR-9/OQ-20/OQ-7: vehicleId filter removes starts that overlap that vehicle's own appointment")
    void vehicleFilter() throws Exception {
      long tech = fx.technician("Tech 1", fx.generalSkill);
      fx.technician("Tech 2", fx.generalSkill);
      long bay = fx.bay("Bay 1", "GENERAL");
      fx.bay("Bay 2", "GENERAL");
      fx.confirmed(tech, bay, fx.vehicle1, "2027-01-05T10:00:00Z", "2027-01-05T11:00:00Z");
      List<String> overlapping = tue("09:15", "09:30", "09:45", "10:00", "10:15", "10:30", "10:45");

      assertThat(listedStarts(fx.london, fx.oil, TUE, null)).as("no filter: other resources free")
          .hasSize(33).containsAll(overlapping);
      assertThat(listedStarts(fx.london, fx.oil, TUE, fx.vehicle3)).as("another vehicle").hasSize(33);
      assertThat(listedStarts(fx.london, fx.oil, TUE, fx.vehicle1)).as("the busy vehicle")
          .hasSize(33 - 7).doesNotContainAnyElementsOf(overlapping);
      availability(fx.london, fx.oil, TUE, fx.vehicle1).andExpect(jsonPath("$.vehicleId").value(fx.vehicle1));
    }

    @Test
    @DisplayName("REQ-1.3/D4-4: unknown dealership, service type or vehicle -> 404 NOT_FOUND")
    void unknownReferences() throws Exception {
      availability(999, fx.oil, TUE, null).andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("NOT_FOUND"))
          .andExpect(jsonPath("$.detail").value("Dealership 999 does not exist"));
      availability(fx.london, 999, TUE, null).andExpect(status().isNotFound())
          .andExpect(jsonPath("$.detail").value("Service type 999 does not exist"));
      availability(fx.london, fx.oil, TUE, 999L).andExpect(status().isNotFound())
          .andExpect(jsonPath("$.detail").value("Vehicle 999 does not exist"));
    }

    @Test
    @DisplayName("OQ-22/D4-4: missing or invalid parameters -> 400 INVALID_REQUEST")
    void invalidParameters() throws Exception {
      String url = "/api/v1/dealerships/" + fx.london + "/availability";
      for (var request : List.of(
          get(url).param("date", TUE),
          get(url).param("serviceTypeId", String.valueOf(fx.oil)),
          get(url).param("serviceTypeId", String.valueOf(fx.oil)).param("date", "05/01/2027"),
          get(url).param("serviceTypeId", "abc").param("date", TUE),
          get(url).param("serviceTypeId", "0").param("date", TUE),
          get(url).param("serviceTypeId", String.valueOf(fx.oil)).param("date", TUE).param("vehicleId", "-1"),
          get("/api/v1/dealerships/0/availability").param("serviceTypeId", String.valueOf(fx.oil))
              .param("date", TUE))) {
        mvc.perform(request)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
      }
    }
  }

  @Nested
  @DisplayName("T4.2/OQ-21/OQ-1: \"now\" and DST at API level (TestClock moved)")
  class ClockAndDst {

    @Test
    @DisplayName("OQ-21/G1/D4-4: today's starts at or before now are not listed, and booking one gives 422")
    void todayBeforeNow() throws Exception {
      fx.technician("Tech", fx.generalSkill);
      fx.bay("Bay", "GENERAL");
      clock.set("2027-01-05T10:07:00Z");

      List<String> starts = listedStarts(fx.london, fx.oil, TUE, null);

      assertThat(starts.getFirst()).as("first start strictly after now, on the grid").isEqualTo("2027-01-05T10:15:00Z");
      assertThat(starts).hasSize(24).doesNotContainAnyElementsOf(tue("08:00", "10:00"));
      book(fx.vehicle1, fx.oil, fx.london, "2027-01-05T10:00:00Z")
          .andExpect(status().isUnprocessableContent())
          .andExpect(jsonPath("$.code").value("START_TIME_IN_PAST"));
      book(fx.vehicle1, fx.oil, fx.london, starts.getFirst()).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("OQ-1/OQ-5/D4-7: London fall-back day 2027-10-31 through the API: local 01:00-01:45 listed twice "
        + "with different offsets, and both 01:30 starts book")
    void fallBackDay() throws Exception {
      fx.technician("Tech", fx.generalSkill);
      fx.bay("Bay", "GENERAL");
      fx.openingHours(fx.london, open(7, "00:00", "03:00"));
      clock.set("2027-10-01T00:00:00Z");

      String body = availability(fx.london, fx.oil, "2027-10-31", null)
          .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
      List<String> local = JsonPath.read(body, "$.startTimes[*].localStartTime");
      List<String> utc = JsonPath.read(body, "$.startTimes[*].startTime");

      assertThat(local).containsExactly(
          "2027-10-31T00:00:00+01:00", "2027-10-31T00:15:00+01:00", "2027-10-31T00:30:00+01:00",
          "2027-10-31T00:45:00+01:00", "2027-10-31T01:00:00+01:00", "2027-10-31T01:15:00+01:00",
          "2027-10-31T01:30:00+01:00", "2027-10-31T01:45:00+01:00",
          "2027-10-31T01:00:00Z", "2027-10-31T01:15:00Z", "2027-10-31T01:30:00Z", "2027-10-31T01:45:00Z",
          "2027-10-31T02:00:00Z");
      assertThat(utc).doesNotHaveDuplicates().hasSize(13);

      // The two "01:30" are different instants, one hour apart: one technician can take both (back-to-back, OQ-2).
      book(fx.vehicle1, fx.oil, fx.london, "2027-10-31T01:30:00+01:00")
          .andExpect(status().isCreated())
          .andExpect(jsonPath("$.startTime").value("2027-10-31T00:30:00Z"));
      book(fx.vehicle3, fx.oil, fx.london, "2027-10-31T01:30:00Z")
          .andExpect(status().isCreated())
          .andExpect(jsonPath("$.startTime").value("2027-10-31T01:30:00Z"));
    }
  }

  @Nested
  @DisplayName("OQ-7/D4-6/OQ-23: SQL statements counted with Hibernate statistics")
  class QueryCount {

    @Test
    @DisplayName("OQ-7/D6-2: an open day costs exactly 4 more statements than a closed day (one per resource type, "
        + "plus the technician shifts since Phase 6), independent of how many starts are listed")
    void fourQueriesPerOpenDay() throws Exception {
      for (int i = 1; i <= 4; i++) {
        long tech = fx.technician("Tech " + i, fx.generalSkill);
        long bay = fx.bay("Bay " + i, "GENERAL");
        fx.confirmed(tech, bay, i % 2 == 0 ? fx.vehicle1 : fx.vehicle2,
            "2027-01-05T%02d:00:00Z".formatted(i + 7), "2027-01-05T%02d:30:00Z".formatted(i + 7));
      }

      long closed = statementsFor(() -> availability(fx.london, fx.oil, "2027-01-09", fx.vehicle1)
          .andExpect(status().isOk()));
      long open = statementsFor(() -> availability(fx.london, fx.oil, TUE, fx.vehicle1)
          .andExpect(status().isOk()));
      long openNoVehicle = statementsFor(() -> availability(fx.london, fx.oil, TUE, null)
          .andExpect(status().isOk()));

      System.out.printf("OQ-7 statements: closed day %d, open day %d, open day without vehicle %d%n",
          closed, open, openNoVehicle);
      // Phase 6 (T6.1, D6-2): +1 for the shift query, made only when the day has a candidate start.
      assertThat(open - closed).as("technicians + bays + vehicle + shifts, not one query per slot").isEqualTo(4);
      assertThat(openNoVehicle).as("no vehicle query and no vehicle lookup without vehicleId").isEqualTo(open - 2);
    }
  }

  @Nested
  @DisplayName("T4.3/OQ-7/D4-3: every listed start can be booked, and only those")
  class ListedMeansBookable {

    /**
     * Lunch break; two technicians and two bays with appointments, so that 10:00-10:30 has no technician and
     * 14:30-15:00 has no bay. Vehicles 1 and 2 hold the appointments; the tests book vehicle 3.
     */
    void scenario() {
      fx.openingHours(fx.london, open(2, "08:00", "12:00"), open(2, "13:00", "17:00"));
      long a = fx.technician("A", fx.generalSkill);
      long b = fx.technician("B", fx.generalSkill);
      fx.technician("EV only", fx.evSkill);
      long x = fx.bay("X", "GENERAL");
      long y = fx.bay("Y", "GENERAL");
      fx.bay("EV", "EV");
      fx.confirmed(a, x, fx.vehicle1, "2027-01-05T09:00:00Z", "2027-01-05T11:00:00Z");
      fx.confirmed(b, y, fx.vehicle2, "2027-01-05T10:00:00Z", "2027-01-05T10:30:00Z");
      fx.confirmed(a, x, fx.vehicle1, "2027-01-05T14:00:00Z", "2027-01-05T15:00:00Z");
      fx.confirmed(b, y, fx.vehicle2, "2027-01-05T14:30:00Z", "2027-01-05T15:30:00Z");
    }

    @Test
    @DisplayName("T4.3: all 96 quarter hours of the day, each on fresh data: 201 if and only if it was listed")
    void listedIffBookable() throws Exception {
      scenario();
      Set<String> listed = new LinkedHashSet<>(listedStarts(fx.london, fx.oil, TUE, fx.vehicle3));
      assertThat(listed).as("the scenario lists something and removes something").hasSizeBetween(10, 25);

      List<String> mismatches = new ArrayList<>();
      for (Instant t = Instant.parse(TUE + "T00:00:00Z"); t.isBefore(Instant.parse("2027-01-06T00:00:00Z"));
          t = t.plus(Duration.ofMinutes(15))) {
        fx = BookingFixture.fresh(jdbc);
        scenario();
        int status = book(fx.vehicle3, fx.oil, fx.london, t.toString()).andReturn().getResponse().getStatus();
        assertThat(status).as("refusals are 409 or 422, never an error, at %s", t).isIn(201, 409, 422);
        if ((status == 201) != listed.contains(t.toString())) {
          mismatches.add(t + " listed=" + listed.contains(t.toString()) + " booking=" + status);
        }
      }
      assertThat(mismatches).as("T4.3 listing and booking agree on every start").isEmpty();
    }

    @Test
    @DisplayName("T4.3: booking a listed start removes exactly the starts that overlap it (one technician, one bay)")
    void bookingRemovesFromList() throws Exception {
      fx.technician("Tech", fx.generalSkill);
      fx.bay("Bay", "GENERAL");
      List<String> before = listedStarts(fx.london, fx.oil, TUE, null);

      book(fx.vehicle3, fx.oil, fx.london, "2027-01-05T09:00:00Z").andExpect(status().isCreated());

      List<String> after = listedStarts(fx.london, fx.oil, TUE, null);
      List<String> removed = new ArrayList<>(before);
      removed.removeAll(after);
      assertThat(removed).containsExactlyElementsOf(
          tue("08:15", "08:30", "08:45", "09:00", "09:15", "09:30", "09:45"));
      assertThat(after).contains(tue("08:00", "10:00").toArray(String[]::new));
    }
  }
}
