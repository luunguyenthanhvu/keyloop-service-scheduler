package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import vuluu.com.keyloopservicescheduler.booking.support.AbstractApiIT;

/**
 * {@code suggestedStartTimes} on 409 NOT_BOOKABLE (T4.4, OQ-6, D4-5, D4-6), built on the F4 computation (D4-3).
 * Fixed clock: now = Monday 2027-01-04T00:00Z; horizon now + 90 days = Sunday 2027-04-04T00:00Z. The race path is in
 * BookingConcurrencyIT; the flow walk is F5FlowIT.
 */
class SuggestionsApiIT extends AbstractApiIT {

  static List<String> suggested(ResultActions refused) throws Exception {
    String body = refused.andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("NOT_BOOKABLE"))
        .andReturn().getResponse().getContentAsString();
    return JsonPath.read(body, "$.suggestedStartTimes[*].startTime");
  }

  @Test
  @DisplayName("T4.4/OQ-6: same day: the next 3 bookable starts strictly after the desired start, with local times")
  void sameDay() throws Exception {
    long tech = fx.technician("Only technician", fx.generalSkill);
    long bay = fx.bay("Only bay", "GENERAL");
    fx.confirmed(tech, bay, fx.vehicle2, "2027-01-05T09:00:00Z", "2027-01-05T10:00:00Z");

    ResultActions refused = book(fx.vehicle1, fx.oil, fx.london, "2027-01-05T09:00:00Z");

    assertThat(suggested(refused))
        .containsExactly("2027-01-05T10:00:00Z", "2027-01-05T10:15:00Z", "2027-01-05T10:30:00Z");
    refused
        .andExpect(jsonPath("$.reasons[0]").value("NO_QUALIFIED_TECHNICIAN_AVAILABLE"))
        .andExpect(jsonPath("$.suggestedStartTimes[0].endTime").value("2027-01-05T11:00:00Z"))
        .andExpect(jsonPath("$.suggestedStartTimes[0].localStartTime").value("2027-01-05T10:00:00Z"));
  }

  @Test
  @DisplayName("T4.4/OQ-6/OQ-3: nothing left on Friday -> rolls over past the closed weekend to Monday 08:00")
  void rolloverSkipsClosedDays() throws Exception {
    long tech = fx.technician("Only technician", fx.generalSkill);
    long bay = fx.bay("Only bay", "GENERAL");
    fx.confirmed(tech, bay, fx.vehicle2, "2027-01-08T16:00:00Z", "2027-01-08T17:00:00Z");

    assertThat(suggested(book(fx.vehicle1, fx.oil, fx.london, "2027-01-08T16:00:00Z")))
        .containsExactly("2027-01-11T08:00:00Z", "2027-01-11T08:15:00Z", "2027-01-11T08:30:00Z");
  }

  @Test
  @DisplayName("T4.4/OQ-21/D4-6: near the horizon fewer than 3 exist -> only those (here 1, in BST)")
  void fewerNearHorizon() throws Exception {
    long tech = fx.technician("Only technician", fx.generalSkill);
    long bay = fx.bay("Only bay", "GENERAL");
    // Last open day before the horizon: Friday 2027-04-02, London is UTC+1. Busy 15:00-16:00 local.
    fx.confirmed(tech, bay, fx.vehicle2, "2027-04-02T14:00:00Z", "2027-04-02T15:00:00Z");

    ResultActions refused = book(fx.vehicle1, fx.oil, fx.london, "2027-04-02T15:00:00+01:00");

    assertThat(suggested(refused)).containsExactly("2027-04-02T15:00:00Z");
    refused.andExpect(jsonPath("$.suggestedStartTimes[0].localStartTime").value("2027-04-02T16:00:00+01:00"));
  }

  @Test
  @DisplayName("T4.4/OQ-20/D4-5: vehicle clash -> suggestions avoid the vehicle's other appointment, "
      + "although technicians and bays are free")
  void vehicleClash() throws Exception {
    long tech = fx.technician("Tech 1", fx.generalSkill);
    fx.technician("Tech 2", fx.generalSkill);
    long bay = fx.bay("Bay 1", "GENERAL");
    fx.bay("Bay 2", "GENERAL");
    fx.confirmed(tech, bay, fx.vehicle1, "2027-01-05T09:00:00Z", "2027-01-05T10:00:00Z");

    ResultActions refused = book(fx.vehicle1, fx.oil, fx.london, "2027-01-05T09:00:00Z");

    assertThat(suggested(refused))
        .containsExactly("2027-01-05T10:00:00Z", "2027-01-05T10:15:00Z", "2027-01-05T10:30:00Z");
    refused.andExpect(jsonPath("$.reasons[0]").value("VEHICLE_ALREADY_BOOKED"));
  }

  @Test
  @DisplayName("T4.4/OQ-6: booking the first suggestion succeeds")
  void firstSuggestionBooks() throws Exception {
    long tech = fx.technician("Only technician", fx.generalSkill);
    long bay = fx.bay("Only bay", "GENERAL");
    fx.confirmed(tech, bay, fx.vehicle2, "2027-01-05T09:00:00Z", "2027-01-05T10:30:00Z");

    List<String> suggestions = suggested(book(fx.vehicle1, fx.oil, fx.london, "2027-01-05T09:00:00Z"));

    book(fx.vehicle1, fx.oil, fx.london, suggestions.getFirst())
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.startTime").value("2027-01-05T10:30:00Z"));
  }

  @Test
  @DisplayName("D4-5/D4-6: no qualified technician at all -> suggestedStartTimes is [], never absent")
  void nothingFound() throws Exception {
    fx.technician("EV only", fx.evSkill);
    fx.bay("Bay", "GENERAL");

    book(fx.vehicle1, fx.oil, fx.london, "2027-01-05T09:00:00Z")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.suggestedStartTimes").isArray())
        .andExpect(jsonPath("$.suggestedStartTimes").isEmpty());
  }

  @Test
  @DisplayName("D4-6/OQ-23: each extra open day the suggestion walk loads costs exactly 3 statements; the closed "
      + "weekend costs none")
  void suggestionCostPerDay() throws Exception {
    long tech = fx.technician("Only technician", fx.generalSkill);
    long bay = fx.bay("Only bay", "GENERAL");
    // Walk from Friday 16:00: Friday has no later candidate and the weekend is closed (no query). First run: Monday
    // has free starts (1 day loaded). Then Monday is booked full, so the walk loads Monday and Tuesday (2 days).
    fx.confirmed(tech, bay, fx.vehicle2, "2027-01-08T16:00:00Z", "2027-01-08T17:00:00Z");
    long oneDay = statementsFor(() -> suggested(book(fx.vehicle3, fx.oil, fx.london, "2027-01-08T16:00:00Z")));
    fx.confirmed(tech, bay, fx.vehicle2, "2027-01-11T08:00:00Z", "2027-01-11T17:00:00Z");

    long twoDays = statementsFor(() -> assertThat(suggested(
        book(fx.vehicle3, fx.oil, fx.london, "2027-01-08T16:00:00Z")))
        .containsExactly("2027-01-12T08:00:00Z", "2027-01-12T08:15:00Z", "2027-01-12T08:30:00Z"));

    System.out.printf("D4-6 statements: walk loading 1 open day %d, 2 open days %d%n", oneDay, twoDays);
    assertThat(twoDays - oneDay).as("one more open day loaded = technicians + bays + vehicle").isEqualTo(3);
  }

  @Test
  @DisplayName("D4-5: 400, 404 and 422 get no suggestedStartTimes")
  void onlyOnConflicts() throws Exception {
    fx.technician("Tech", fx.generalSkill);
    fx.bay("Bay", "GENERAL");

    book(fx.vehicle1, fx.oil, fx.london, "2027-01-05T09:10:00Z").andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.suggestedStartTimes").doesNotExist());
    book(999, fx.oil, fx.london, "2027-01-05T09:00:00Z").andExpect(status().isNotFound())
        .andExpect(jsonPath("$.suggestedStartTimes").doesNotExist());
    book(fx.vehicle1, fx.oil, fx.london, "2027-01-05T18:00:00Z").andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.suggestedStartTimes").doesNotExist());
  }
}
