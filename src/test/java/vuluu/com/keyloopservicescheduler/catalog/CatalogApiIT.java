package vuluu.com.keyloopservicescheduler.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vuluu.com.keyloopservicescheduler.booking.support.BookingFixture.open;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import vuluu.com.keyloopservicescheduler.booking.support.AbstractApiIT;

/**
 * Read-only reference data (T5.6, OQ-15). The rows are the test's own (BookingFixture, shaped like the demo seed: a
 * second dealership in another zone with a lunch break, one duration override); never the seed itself.
 */
class CatalogApiIT extends AbstractApiIT {

  DocumentContext getJson(String path) throws Exception {
    return JsonPath.parse(mvc.perform(get(path)).andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString());
  }

  @Test
  @DisplayName("T5.6: GET /api/v1/dealerships lists every dealership by id with zone, opening hours and overrides")
  void dealerships() throws Exception {
    long hcm = fx.dealership("Ho Chi Minh", "Asia/Ho_Chi_Minh");
    fx.openingHours(hcm, open(6, "13:00", "17:30"), open(6, "08:00", "12:00"), open(1, "08:00", "12:00"));

    DocumentContext json = getJson("/api/v1/dealerships");

    assertThat(json.read("$[*].id", List.class)).containsExactly((int) fx.london, (int) hcm);
    assertThat(json.read("$[0].name", String.class)).isEqualTo("London");
    assertThat(json.read("$[0].timeZone", String.class)).isEqualTo("Europe/London");
    assertThat(json.read("$[0].openingHours[*].dayOfWeek", List.class))
        .containsExactly("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY");
    assertThat(json.read("$[0].openingHours[0].opens", String.class)).isEqualTo("08:00:00");
    assertThat(json.read("$[0].openingHours[0].closes", String.class)).isEqualTo("17:00:00");
    assertThat(json.read("$[0].serviceDurations", List.class)).hasSize(1);
    assertThat(json.read("$[0].serviceDurations[0].serviceTypeId", Integer.class)).isEqualTo((int) fx.annual);
    assertThat(json.read("$[0].serviceDurations[0].durationMinutes", Integer.class)).isEqualTo(150);
    // Ordered by day, then opening time (lunch break shows as two Saturday intervals); no override -> [].
    assertThat(json.read("$[1].timeZone", String.class)).isEqualTo("Asia/Ho_Chi_Minh");
    assertThat(json.read("$[1].openingHours[*].dayOfWeek", List.class))
        .containsExactly("MONDAY", "SATURDAY", "SATURDAY");
    assertThat(json.read("$[1].openingHours[*].opens", List.class)).containsExactly("08:00:00", "08:00:00", "13:00:00");
    assertThat(json.read("$[1].serviceDurations", List.class)).isEmpty();
  }

  @Test
  @DisplayName("T5.6: GET /api/v1/service-types lists every service type by id with duration, skill code and bay type")
  void serviceTypes() throws Exception {
    DocumentContext json = getJson("/api/v1/service-types");

    assertThat(json.read("$[*].id", List.class)).containsExactly((int) fx.oil, (int) fx.evCheck, (int) fx.annual);
    assertThat(json.read("$[*].code", List.class)).containsExactly("OIL", "EV_CHECK", "ANNUAL");
    assertThat(json.read("$[*].defaultDurationMinutes", List.class)).containsExactly(60, 90, 120);
    assertThat(json.read("$[*].requiredSkill", List.class)).containsExactly("GEN", "EV", "GEN");
    assertThat(json.read("$[*].requiredBayType", List.class)).containsExactly("GENERAL", "EV", "GENERAL");
  }

  @Test
  @DisplayName("T5.6/P-8: no entity fields leak: each item has exactly the documented keys")
  void onlyDocumentedFields() throws Exception {
    DocumentContext dealerships = getJson("/api/v1/dealerships");
    assertThat(dealerships.read("$[0]", Map.class).keySet())
        .containsExactlyInAnyOrder("id", "name", "timeZone", "openingHours", "serviceDurations");
    assertThat(dealerships.read("$[0].openingHours[0]", Map.class).keySet())
        .containsExactlyInAnyOrder("dayOfWeek", "opens", "closes");
    assertThat(dealerships.read("$[0].serviceDurations[0]", Map.class).keySet())
        .containsExactlyInAnyOrder("serviceTypeId", "durationMinutes");
    assertThat(getJson("/api/v1/service-types").read("$[0]", Map.class).keySet()).containsExactlyInAnyOrder(
        "id", "code", "name", "defaultDurationMinutes", "requiredSkill", "requiredBayType");
  }

  @Test
  @DisplayName("T5.6/OQ-23: a fixed number of queries whatever the row count (3 for dealerships, 2 for service types)")
  void fixedQueryCount() throws Exception {
    fx.dealership("Second", "Europe/Paris");
    fx.dealership("Third", "Asia/Tokyo");

    assertThat(statementsFor(() -> getJson("/api/v1/dealerships"))).isEqualTo(3);
    assertThat(statementsFor(() -> getJson("/api/v1/service-types"))).isEqualTo(2);
  }
}
