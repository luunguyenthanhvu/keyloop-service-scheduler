package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;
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
import org.springframework.mock.web.MockHttpServletResponse;
import vuluu.com.keyloopservicescheduler.booking.service.ResourceClash;
import vuluu.com.keyloopservicescheduler.booking.support.AbstractApiIT;
import vuluu.com.keyloopservicescheduler.booking.support.BookingFixture;
import vuluu.com.keyloopservicescheduler.booking.support.RecordingAttemptListener.Attempt;
import vuluu.com.keyloopservicescheduler.booking.support.RecordingAttemptListener.Clash;

/**
 * Technician shifts through the API (Phase 6, T6.1, OQ-11, D6-1..D6-3) on PostgreSQL 16. One rule,
 * {@code TechnicianShifts.allows}, serves the pre-check (F1.6), the retry re-query (F1.8c), the day listing (F4) and the
 * suggestions (F5). Fixed clock: now = Monday 2027-01-04T00:00Z; London is UTC in January, open Mon-Fri 08:00-17:00.
 */
class ShiftApiIT extends AbstractApiIT {

  static final String TUE = "2027-01-05";

  static String tue(String hhmm) {
    return TUE + "T" + hhmm + ":00Z";
  }

  /** Mon-Fri, the same interval every day. */
  static Object[][] weekdays(String starts, String ends) {
    Object[][] days = new Object[5][];
    for (int d = 1; d <= 5; d++) {
      days[d - 1] = open(d, starts, ends);
    }
    return days;
  }

  @Nested
  @DisplayName("T6.1/OQ-11: one qualified technician who works Mon-Fri 08:00-13:00 (shorter than the opening hours)")
  class MorningShift {

    long alice;

    void scenario() {
      alice = fx.technician("Alice", fx.generalSkill);
      fx.shifts(alice, weekdays("08:00", "13:00"));
      fx.bay("Bay", "GENERAL");
    }

    @Test
    @DisplayName("T6.1/D6-3: booking 14:00 (open, bay free, technician idle but off shift) -> 409 "
        + "NO_QUALIFIED_TECHNICIAN_AVAILABLE, nothing written")
    void offShiftRefused() throws Exception {
      scenario();

      book(fx.vehicle1, fx.oil, fx.london, tue("14:00"))
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("NOT_BOOKABLE"))
          .andExpect(jsonPath("$.reasons.length()").value(1))
          .andExpect(jsonPath("$.reasons[0]").value("NO_QUALIFIED_TECHNICIAN_AVAILABLE"));
      assertThat(fx.appointmentCount()).isZero();
    }

    @Test
    @DisplayName("T6.1: booking 12:00-13:00 (ends exactly at the shift end, OQ-2) -> 201 with Alice")
    void lastStartInsideShiftBooked() throws Exception {
      scenario();

      book(fx.vehicle1, fx.oil, fx.london, tue("12:00"))
          .andExpect(status().isCreated())
          .andExpect(jsonPath("$.technician.id").value(alice));
    }

    @Test
    @DisplayName("T6.1/F4/OQ-7: the day listing stops at 12:00, the last 60-minute start that ends by 13:00")
    void listingHidesOffShiftStarts() throws Exception {
      scenario();

      List<String> listed = listedStarts(fx.london, fx.oil, TUE, null);

      assertThat(listed).first().isEqualTo(tue("08:00"));
      assertThat(listed).last().isEqualTo(tue("12:00"));
      assertThat(listed).hasSize(17).doesNotContain(tue("12:15"), tue("14:00"), tue("16:00"));
    }

    @Test
    @DisplayName("T6.1/F5/D4-5: suggestions after a refused 14:00 skip the afternoon: next morning 08:00, 08:15, 08:30")
    void suggestionsSkipOffShift() throws Exception {
      scenario();

      String body = book(fx.vehicle1, fx.oil, fx.london, tue("14:00"))
          .andExpect(status().isConflict()).andReturn().getResponse().getContentAsString();

      assertThat((List<String>) JsonPath.read(body, "$.suggestedStartTimes[*].startTime")).containsExactly(
          "2027-01-06T08:00:00Z", "2027-01-06T08:15:00Z", "2027-01-06T08:30:00Z");
    }

    @Test
    @DisplayName("D6-1: a second qualified technician without shift rows works the opening hours: 14:00 -> 201 with him")
    void technicianWithoutShiftsCovers() throws Exception {
      scenario();
      long ben = fx.technician("Ben", fx.generalSkill);

      book(fx.vehicle1, fx.oil, fx.london, tue("14:00"))
          .andExpect(status().isCreated())
          .andExpect(jsonPath("$.technician.id").value(ben));
    }

    @Test
    @DisplayName("D6-1: with shift rows, a weekday without a row is a day off (Mon-Thu shifts: Friday lists nothing)")
    void dayWithoutRowIsOff() throws Exception {
      long tech = fx.technician("Mon-Thu only", fx.generalSkill);
      fx.shifts(tech, open(1, "08:00", "17:00"), open(2, "08:00", "17:00"), open(3, "08:00", "17:00"),
          open(4, "08:00", "17:00"));
      fx.bay("Bay", "GENERAL");

      assertThat(listedStarts(fx.london, fx.oil, "2027-01-08", null)).as("Friday").isEmpty();
      book(fx.vehicle1, fx.oil, fx.london, "2027-01-08T09:00:00Z").andExpect(status().isConflict())
          .andExpect(jsonPath("$.reasons[0]").value("NO_QUALIFIED_TECHNICIAN_AVAILABLE"));
    }
  }

  @Nested
  @DisplayName("T4.3/T6.1/D4-3: with shifts, every listed start can be booked, and only those")
  class ListedMeansBookableWithShifts {

    /**
     * Three qualified technicians. A works Tuesday 10:00-14:00. B has no shift but is booked 08:00-12:00 and
     * 13:00-17:00 (free only 12:00-13:00). C works Tuesday 08:00-09:30 and 15:00-16:00. Bays X and Y are free; B's
     * appointments use bay Z. Vehicles 1 and 2 hold B's appointments; the test books vehicle 3.
     */
    void scenario() {
      long a = fx.technician("A", fx.generalSkill);
      long b = fx.technician("B", fx.generalSkill);
      long c = fx.technician("C", fx.generalSkill);
      fx.shifts(a, open(2, "10:00", "14:00"));
      fx.shifts(c, open(2, "08:00", "09:30"), open(2, "15:00", "16:00"));
      fx.bay("X", "GENERAL");
      fx.bay("Y", "GENERAL");
      long z = fx.bay("Z", "GENERAL");
      fx.confirmed(b, z, fx.vehicle1, tue("08:00"), tue("12:00"));
      fx.confirmed(b, z, fx.vehicle2, tue("13:00"), tue("17:00"));
    }

    @Test
    @DisplayName("T4.3/T6.1: all 96 quarter hours of Tuesday, each on fresh data: 201 if and only if it was listed")
    void listedIffBookable() throws Exception {
      scenario();
      Set<String> listed = new LinkedHashSet<>(listedStarts(fx.london, fx.oil, TUE, fx.vehicle3));
      // C 08:00-08:30 (3), A 10:00-13:00 (13), B 12:00 (already covered by A), C 15:00 (1).
      assertThat(listed).as("the shifts shape the listing").containsExactlyElementsOf(List.of(
          tue("08:00"), tue("08:15"), tue("08:30"),
          tue("10:00"), tue("10:15"), tue("10:30"), tue("10:45"), tue("11:00"), tue("11:15"), tue("11:30"),
          tue("11:45"), tue("12:00"), tue("12:15"), tue("12:30"), tue("12:45"), tue("13:00"),
          tue("15:00")));

      List<String> mismatches = new ArrayList<>();
      for (Instant t = Instant.parse(tue("00:00")); t.isBefore(Instant.parse("2027-01-06T00:00:00Z"));
          t = t.plus(Duration.ofMinutes(15))) {
        fx = BookingFixture.fresh(jdbc);
        scenario();
        int status = book(fx.vehicle3, fx.oil, fx.london, t.toString()).andReturn().getResponse().getStatus();
        assertThat(status).as("refusals are 409 or 422, never an error, at %s", t).isIn(201, 409, 422);
        if ((status == 201) != listed.contains(t.toString())) {
          mismatches.add(t + " listed=" + listed.contains(t.toString()) + " booking=" + status);
        }
      }
      assertThat(mismatches).as("T4.3 listing and booking agree on every start, with shifts").isEmpty();
    }
  }

  @Nested
  @DisplayName("T6.1/D6-2/F1.8c: the retry re-query never picks an off-shift technician (forced race, P-3)")
  class RetryReQuery {

    static final String START = "2027-01-05T14:00:00Z";
    static final String END = "2027-01-05T15:00:00Z";

    @Test
    @DisplayName("T6.1/F1.8c/F1.8e: technician taken, the only other free qualified technician is off shift -> 409 "
        + "SLOT_TAKEN_CONCURRENTLY, the off-shift technician is never tried")
    void onlyOffShiftTechnicianLeft() throws Exception {
      long tech1 = fx.technician("No shift", fx.generalSkill);
      long morning = fx.technician("Morning shift", fx.generalSkill);
      fx.shifts(morning, weekdays("08:00", "13:00"));
      long bay1 = fx.bay("Bay 1", "GENERAL");
      long bay2 = fx.bay("Bay 2", "GENERAL");
      competitorBeforeFirstAttempt(tech1, bay2, fx.vehicle2);

      MockHttpServletResponse r = book(fx.vehicle1, fx.oil, fx.london, START).andReturn().getResponse();

      assertThat(r.getStatus()).as("F1.8e 409").isEqualTo(409);
      assertThat((List<String>) JsonPath.read(r.getContentAsString(), "$.reasons"))
          .containsExactly("SLOT_TAKEN_CONCURRENTLY");
      assertThat(attempts.clashes()).as("F1.8a").containsExactly(new Clash(1, ResourceClash.TECHNICIAN));
      assertThat(attempts.attempts()).as("F1.8c: the off-shift technician was free but not a candidate")
          .containsExactly(new Attempt(1, tech1, bay1));
    }

    @Test
    @DisplayName("T6.1/F1.8c: technician taken, one off-shift and one on-shift technician free -> 201 with the "
        + "on-shift one, same bay")
    void onShiftReplacementChosen() throws Exception {
      long tech1 = fx.technician("No shift", fx.generalSkill);
      long morning = fx.technician("Morning shift", fx.generalSkill);
      fx.shifts(morning, weekdays("08:00", "13:00"));
      long afternoon = fx.technician("Afternoon shift", fx.generalSkill);
      fx.shifts(afternoon, weekdays("13:00", "17:00"));
      long bay1 = fx.bay("Bay 1", "GENERAL");
      long bay2 = fx.bay("Bay 2", "GENERAL");
      competitorBeforeFirstAttempt(tech1, bay2, fx.vehicle2);

      MockHttpServletResponse r = book(fx.vehicle1, fx.oil, fx.london, START).andReturn().getResponse();

      assertThat(r.getStatus()).as("F1.9 201 after the retry").isEqualTo(201);
      assertThat(attempts.attempts()).as("F1.8c: only the on-shift technician replaces, the bay is kept")
          .containsExactly(new Attempt(1, tech1, bay1), new Attempt(2, afternoon, bay1));
    }

    /** Commits a CONFIRMED appointment on {@code technician} for the same slot just before attempt 1 (T3.6). */
    private void competitorBeforeFirstAttempt(long technician, long bay, long vehicle) {
      attempts.beforeInsertDo((attempt, technicianId, bayId) -> {
        if (attempt == 1) {
          fx.confirmed(technician, bay, vehicle, START, END);
        }
      });
    }
  }

  @Nested
  @DisplayName("D6-2/OQ-23: the shift rule costs at most one query per path, never one per technician")
  class QueryCount {

    long countWith(int technicians, ThrowingRunnable action) throws Exception {
      fx = BookingFixture.fresh(jdbc);
      fx.bay("Bay", "GENERAL");
      for (int i = 1; i <= technicians; i++) {
        long tech = fx.technician("Tech " + i, fx.generalSkill);
        fx.shifts(tech, weekdays("08:00", "13:00"));
      }
      return statementsFor(action);
    }

    @Test
    @DisplayName("D6-2: listing (F4), booking (F1) and a refused booking with suggestions (F5) cost the same with 1 or "
        + "5 technicians on shifts")
    void independentOfTechnicianCount() throws Exception {
      ThrowingRunnable listing = () -> availability(fx.london, fx.oil, TUE, fx.vehicle1).andExpect(status().isOk());
      ThrowingRunnable booking = () -> book(fx.vehicle1, fx.oil, fx.london, tue("09:00"))
          .andExpect(status().isCreated());
      ThrowingRunnable refused = () -> book(fx.vehicle1, fx.oil, fx.london, tue("14:00"))
          .andExpect(status().isConflict());

      for (ThrowingRunnable action : List.of(listing, booking, refused)) {
        long one = countWith(1, action);
        long five = countWith(5, action);
        assertThat(five).as("same statements for 1 and 5 technicians").isEqualTo(one);
      }
    }

    @Test
    @DisplayName("D6-2/OQ-7: a closed day still costs no shift query (no candidate start, no query)")
    void closedDayNoShiftQuery() throws Exception {
      long closed = countWith(1, () -> availability(fx.london, fx.oil, "2027-01-09", fx.vehicle1)
          .andExpect(status().isOk()));
      long open = countWith(1, () -> availability(fx.london, fx.oil, TUE, fx.vehicle1).andExpect(status().isOk()));

      assertThat(open - closed).as("technicians + bays + vehicle + shifts").isEqualTo(4);
    }
  }
}
