package vuluu.com.keyloopservicescheduler.booking.web;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.parameters.Parameter;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.stereotype.Component;

/**
 * Values that Swagger UI's "Try it out" fills in, so a demo can press Execute without typing (D7-1, tech lead request
 * 2026-12-22). The booking body is an oil change (service type 1) for vehicle 1 at the London dealership (1) on the
 * next Tuesday at 09:00 London time: bookable on the demo seed ({@code db/seed/V100__demo_data.sql}), on the grid,
 * inside the opening hours and the 90-day window. The availability listing gets the same dealership, service type and
 * day; the appointment id parameters get 1.
 *
 * <p>The day comes from the injected {@link Clock}, so the example never goes stale, unlike a fixed date in an
 * annotation. Under the fixed test clock it is constant, so the committed spec stays deterministic (D5-7). springdoc
 * caches the spec after the first request, so the day is the next Tuesday after the application started. The
 * {@code Idempotency-Key} header and the optional {@code vehicleId} filter get no example on purpose: Swagger UI would
 * send a prefilled value on every Execute. Swagger UI also prefills a parameter from its schema's example, so the one
 * on the header's {@code @Schema} in {@link AppointmentController} is removed here: with it, every booking after the
 * first in a demo was answered 422 {@code IDEMPOTENCY_KEY_REUSED} (found while checking the demo, 2026-12-22).
 */
@Component
@RequiredArgsConstructor
public class TryItOutExamples implements OpenApiCustomizer {

  /** The demo seed's London dealership (id 1), open Monday to Friday. */
  static final ZoneId DEMO_ZONE = ZoneId.of("Europe/London");
  static final LocalTime DEMO_TIME = LocalTime.of(9, 0);

  private final Clock clock;

  /**
   * The next Tuesday after today in London (never today), when both demo dealerships are open. Reads only the instant
   * of the clock, like the rest of the application (the test clock supports nothing else).
   */
  static LocalDate demoDay(Clock clock) {
    return LocalDate.ofInstant(clock.instant(), DEMO_ZONE).with(TemporalAdjusters.next(DayOfWeek.TUESDAY));
  }

  /** ISO-8601 with the London offset of that day: {@code Z} in winter, {@code +01:00} in summer. */
  static String demoStartTime(Clock clock) {
    return demoDay(clock).atTime(DEMO_TIME).atZone(DEMO_ZONE).toOffsetDateTime()
        .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
  }

  static Map<String, Object> bookingExample(Clock clock) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("vehicleId", 1);
    body.put("serviceTypeId", 1);
    body.put("dealershipId", 1);
    body.put("startTime", demoStartTime(clock));
    return body;
  }

  @Override
  public void customise(OpenAPI openApi) {
    if (openApi.getPaths() == null) {
      return;
    }
    Operation book = post(openApi, "/api/v1/appointments");
    if (book != null && book.getRequestBody() != null && book.getRequestBody().getContent() != null) {
      MediaType json = book.getRequestBody().getContent().get("application/json");
      if (json != null) {
        json.setExample(bookingExample(clock));
      }
    }
    noExample(book, IdempotencyKeyHeader.NAME);
    Operation availability = get(openApi, "/api/v1/dealerships/{id}/availability");
    example(availability, "id", 1);
    example(availability, "serviceTypeId", 1);
    example(availability, "date", demoDay(clock).toString());
    example(get(openApi, "/api/v1/appointments/{id}"), "id", 1);
    example(post(openApi, "/api/v1/appointments/{id}/cancel"), "id", 1);
  }

  private static Operation get(OpenAPI openApi, String path) {
    PathItem item = openApi.getPaths().get(path);
    return item == null ? null : item.getGet();
  }

  private static Operation post(OpenAPI openApi, String path) {
    PathItem item = openApi.getPaths().get(path);
    return item == null ? null : item.getPost();
  }

  private static void example(Operation operation, String name, Object value) {
    if (operation == null || operation.getParameters() == null) {
      return;
    }
    for (Parameter parameter : operation.getParameters()) {
      if (name.equals(parameter.getName())) {
        parameter.setExample(value);
      }
    }
  }

  /**
   * Removes the parameter's example and its schema's example. Clearing the flag as well keeps swagger-core from
   * writing {@code example: null}.
   */
  private static void noExample(Operation operation, String name) {
    if (operation == null || operation.getParameters() == null) {
      return;
    }
    for (Parameter parameter : operation.getParameters()) {
      if (name.equals(parameter.getName())) {
        parameter.setExample(null);
        if (parameter.getSchema() != null) {
          parameter.getSchema().setExample(null);
          parameter.getSchema().setExampleSetFlag(false);
        }
      }
    }
  }
}
