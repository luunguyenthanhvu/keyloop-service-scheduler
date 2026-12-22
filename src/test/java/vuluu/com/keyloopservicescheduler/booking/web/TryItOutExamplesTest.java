package vuluu.com.keyloopservicescheduler.booking.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Swagger UI "Try it out" values (D7-1, REQ-4.3): the booking example must be bookable on the demo seed whenever the
 * app is started, so its day comes from the clock: the next Tuesday, 09:00 London time.
 */
class TryItOutExamplesTest {

  static Clock at(String instant) {
    return Clock.fixed(Instant.parse(instant), ZoneOffset.UTC);
  }

  @Test
  @DisplayName("D7-1: Monday 2027-01-04 (the test clock) -> Tuesday 2027-01-05 09:00, London on UTC in winter")
  void winter() {
    assertThat(TryItOutExamples.demoStartTime(at("2027-01-04T00:00:00Z"))).isEqualTo("2027-01-05T09:00:00Z");
  }

  @Test
  @DisplayName("D7-1/G1: on a Tuesday the example is the next week's Tuesday, never today (today may be past 09:00)")
  void tuesdayGoesToNextWeek() {
    assertThat(TryItOutExamples.demoDay(at("2027-01-05T06:00:00Z"))).hasToString("2027-01-12");
  }

  @Test
  @DisplayName("D7-1/OQ-1: the day is taken in London time: Monday 23:30 UTC in summer is already Tuesday in London")
  void londonDayNotUtcDay() {
    assertThat(TryItOutExamples.demoStartTime(at("2027-06-07T23:30:00Z"))).isEqualTo("2027-06-15T09:00:00+01:00");
  }

  @Test
  @DisplayName("D7-1/OQ-1: in summer the offset is +01:00, so 09:00 is still 09:00 local")
  void summer() {
    assertThat(TryItOutExamples.demoStartTime(at("2027-06-01T12:00:00Z"))).isEqualTo("2027-06-08T09:00:00+01:00");
  }

  @Test
  @DisplayName("D7-1/REQ-4.3: the customizer fills the booking body and the availability and id parameters only, "
      + "and empties the Idempotency-Key (OQ-18) also where its schema carries an example")
  void customise() {
    MediaType json = new MediaType();
    Schema<String> keySchema = new StringSchema().example("golf-2027-01-05-0900");
    Operation book = new Operation().requestBody(new RequestBody().content(new Content().addMediaType(
        "application/json", json))).addParametersItem(new Parameter().name("Idempotency-Key").in("header")
        .schema(keySchema));
    Operation availability = new Operation().parameters(List.of(
        new Parameter().name("id"), new Parameter().name("serviceTypeId"), new Parameter().name("date"),
        new Parameter().name("vehicleId")));
    Operation getById = new Operation().addParametersItem(new Parameter().name("id"));
    Operation cancel = new Operation().addParametersItem(new Parameter().name("id"));
    OpenAPI openApi = new OpenAPI().paths(new Paths()
        .addPathItem("/api/v1/appointments", new PathItem().post(book))
        .addPathItem("/api/v1/dealerships/{id}/availability", new PathItem().get(availability))
        .addPathItem("/api/v1/appointments/{id}", new PathItem().get(getById))
        .addPathItem("/api/v1/appointments/{id}/cancel", new PathItem().post(cancel)));

    new TryItOutExamples(at("2027-01-04T00:00:00Z")).customise(openApi);

    assertThat(json.getExample()).isEqualTo(Map.of(
        "vehicleId", 1, "serviceTypeId", 1, "dealershipId", 1, "startTime", "2027-01-05T09:00:00Z"));
    assertThat(book.getParameters().getFirst().getExample()).as("Idempotency-Key stays empty").isNull();
    assertThat(keySchema.getExample()).as("Swagger UI prefills from the schema example too: removed").isNull();
    assertThat(keySchema.getExampleSetFlag()).as("not written as example: null").isFalse();
    assertThat(availability.getParameters()).extracting(Parameter::getExample)
        .containsExactly(1, 1, "2027-01-05", null);
    assertThat(getById.getParameters().getFirst().getExample()).isEqualTo(1);
    assertThat(cancel.getParameters().getFirst().getExample()).isEqualTo(1);
  }

  @Test
  @DisplayName("D7-1: a spec without these paths is left alone")
  void missingPaths() {
    OpenAPI empty = new OpenAPI();
    new TryItOutExamples(at("2027-01-04T00:00:00Z")).customise(empty);
    assertThat(empty.getPaths()).isNull();
  }
}
