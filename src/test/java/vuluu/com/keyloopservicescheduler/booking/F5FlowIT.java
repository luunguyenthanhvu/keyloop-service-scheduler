package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import vuluu.com.keyloopservicescheduler.booking.support.AbstractApiIT;

/**
 * Flow F5 "Suggested start times", step by step as drawn in docs/architecture/flows/f5-suggested-start-times.md
 * (plan rule c). Cases are in SuggestionsApiIT, the race path in BookingConcurrencyIT; this test walks one refusal,
 * with a same-day remainder and a rollover, then books a suggestion.
 */
class F5FlowIT extends AbstractApiIT {

  @Test
  @DisplayName("F5/T4.4/OQ-6: a refused booking carries the next 3 starts (same day, then next open day); "
      + "booking the first succeeds")
  void suggestedStartTimesFlow() throws Exception {
    long tech = fx.technician("Only technician", fx.generalSkill);
    long bay = fx.bay("Only bay", "GENERAL");
    // Friday, London = UTC in January, open until 17:00: the only technician and bay are busy 15:00-16:00, so after
    // 15:00 only 16:00 is left that day (16:15 would end after the close).
    fx.confirmed(tech, bay, fx.vehicle2, "2027-01-08T15:00:00Z", "2027-01-08T16:00:00Z");

    // F5.1 F1 refuses at the pre-check (F1.6).
    MockHttpServletResponse r = book(fx.vehicle1, fx.oil, fx.london, "2027-01-08T15:00:00Z")
        .andReturn().getResponse();
    String body = r.getContentAsString();
    assertThat(r.getStatus()).as("F5.1 NOT_BOOKABLE 409").isEqualTo(409);
    assertThat((List<String>) JsonPath.read(body, "$.reasons")).as("F5.1 reasons unchanged by F5")
        .containsExactly("NO_QUALIFIED_TECHNICIAN_AVAILABLE", "NO_BAY_AVAILABLE");

    // F5.2-F5.4 Strictly after 15:00: 16:00 the same day (back-to-back, OQ-2), then Monday after the closed weekend.
    List<String> suggested = JsonPath.read(body, "$.suggestedStartTimes[*].startTime");
    assertThat(suggested).as("F5.4 same day first, then the next open day (Saturday/Sunday closed)")
        .containsExactly("2027-01-08T16:00:00Z", "2027-01-11T08:00:00Z", "2027-01-11T08:15:00Z");

    // F5.5 Each suggestion has UTC and local-with-offset times.
    assertThat((String) JsonPath.read(body, "$.suggestedStartTimes[0].localStartTime"))
        .as("F5.5 local time with offset").isEqualTo("2027-01-08T16:00:00Z");
    assertThat((String) JsonPath.read(body, "$.suggestedStartTimes[0].endTime")).as("F5.5 end")
        .isEqualTo("2027-01-08T17:00:00Z");

    // F5.6 Booking the first suggestion goes through F1 and succeeds.
    MockHttpServletResponse booked = book(fx.vehicle1, fx.oil, fx.london, suggested.getFirst())
        .andReturn().getResponse();
    assertThat(booked.getStatus()).as("F5.6 first suggestion -> 201").isEqualTo(201);
  }
}
