package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static vuluu.com.keyloopservicescheduler.booking.service.BookingTelemetry.CONFLICT;
import static vuluu.com.keyloopservicescheduler.booking.service.BookingTelemetry.DURATION;
import static vuluu.com.keyloopservicescheduler.booking.service.BookingTelemetry.OUTCOME;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.Timer;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import vuluu.com.keyloopservicescheduler.booking.support.AbstractApiIT;

/**
 * Booking meters (OQ-24, T5.3, D5-4, D5-5), asserted as exact deltas on the context's {@link MeterRegistry}: every
 * call to {@code BookingService.book()} adds exactly 1 to the sum of all {@value
 * vuluu.com.keyloopservicescheduler.booking.service.BookingTelemetry#OUTCOME} series, 1 to the expected
 * {@code result}/{@code reason} series and 1 to the timer of the same {@code result}. Now = Mon 2027-01-04 00:00Z.
 */
class BookingMetricsIT extends AbstractApiIT {

  static final String TUE_0900 = "2027-01-05T09:00:00Z";
  static final String TUE_1000 = "2027-01-05T10:00:00Z";

  @Autowired
  MeterRegistry registry;

  /** Every booking counter and timer count, keyed by meter name and tags; missing meters read as 0. */
  Map<String, Double> snapshot() {
    Map<String, Double> values = new TreeMap<>();
    for (Meter meter : registry.getMeters()) {
      String name = meter.getId().getName();
      if (!name.startsWith("booking.")) {
        continue;
      }
      String key = name + meter.getId().getTags();
      if (meter instanceof Counter counter) {
        values.put(key, counter.count());
      } else if (meter instanceof Timer timer) {
        values.put(key, (double) timer.count());
      }
    }
    return values;
  }

  /** The changes between two snapshots, zero changes left out. */
  static Map<String, Double> delta(Map<String, Double> before, Map<String, Double> after) {
    Map<String, Double> changes = new TreeMap<>();
    after.forEach((key, value) -> {
      double change = value - before.getOrDefault(key, 0.0);
      if (change != 0) {
        changes.put(key, change);
      }
    });
    return changes;
  }

  static String outcome(String result, String reason) {
    return OUTCOME + List.of(Tag.of("reason", reason), Tag.of("result", result));
  }

  static String timer(String result) {
    return DURATION + List.of(Tag.of("result", result));
  }

  static String conflict(String resource) {
    return CONFLICT + List.of(Tag.of("resource", resource));
  }

  /** Runs one booking request and returns every booking-meter change it caused. */
  Map<String, Double> changesOf(String vehicleAndStart, int expectedStatus) throws Exception {
    String[] parts = vehicleAndStart.split("@");
    Map<String, Double> before = snapshot();
    book(Long.parseLong(parts[0]), fx.oil, fx.london, parts[1]).andExpect(
        result -> assertThat(result.getResponse().getStatus()).isEqualTo(expectedStatus));
    return delta(before, snapshot());
  }

  Map<String, Double> changesOf(long vehicle, String start, int expectedStatus) throws Exception {
    return changesOf(vehicle + "@" + start, expectedStatus);
  }

  /** Exactly one outcome series and one timer moved, by exactly 1, with matching result; nothing else moved. */
  static void exactlyOne(Map<String, Double> changes, String result, String reason) {
    assertThat(changes).containsExactlyInAnyOrderEntriesOf(Map.of(outcome(result, reason), 1.0, timer(result), 1.0));
  }

  @Test
  @DisplayName("D5-4: 201 -> booking.outcome{confirmed,none} +1 and booking.duration{confirmed} +1, nothing else")
  void confirmed() throws Exception {
    fx.technician("Tech", fx.generalSkill);
    fx.bay("Bay", "GENERAL");

    exactlyOne(changesOf(fx.vehicle1, TUE_0900, 201), "confirmed", "none");
  }

  /** The 7 pre-check combinations of 409 reasons (D5-4), each built on fresh data. */
  enum PreCheck {
    TECHNICIAN("NO_QUALIFIED_TECHNICIAN_AVAILABLE"),
    BAY("NO_BAY_AVAILABLE"),
    VEHICLE("VEHICLE_ALREADY_BOOKED"),
    TECHNICIAN_BAY("NO_QUALIFIED_TECHNICIAN_AVAILABLE+NO_BAY_AVAILABLE"),
    TECHNICIAN_VEHICLE("NO_QUALIFIED_TECHNICIAN_AVAILABLE+VEHICLE_ALREADY_BOOKED"),
    BAY_VEHICLE("NO_BAY_AVAILABLE+VEHICLE_ALREADY_BOOKED"),
    ALL("NO_QUALIFIED_TECHNICIAN_AVAILABLE+NO_BAY_AVAILABLE+VEHICLE_ALREADY_BOOKED");

    final String reason;

    PreCheck(String reason) {
      this.reason = reason;
    }
  }

  @ParameterizedTest(name = "{0}")
  @EnumSource(PreCheck.class)
  @DisplayName("D5-4: 409 from the pre-check -> booking.outcome{not_bookable, reasons joined with + in fixed order} +1")
  void notBookablePreCheck(PreCheck combination) throws Exception {
    String reason = combination.reason;
    boolean techBusy = reason.contains("TECHNICIAN");
    boolean bayBusy = reason.contains("NO_BAY");
    boolean vehicleBusy = reason.contains("VEHICLE");
    // vehicle1 holds the first technician and bay at the requested time when the vehicle must clash; then the extra
    // technician / bay exist only when that resource must stay free.
    if (vehicleBusy) {
      long tech = fx.technician("Busy tech", fx.generalSkill);
      long bay = fx.bay("Busy bay", "GENERAL");
      fx.confirmed(tech, bay, fx.vehicle1, TUE_0900, TUE_1000);
    }
    if (!techBusy) {
      fx.technician("Free tech", fx.generalSkill);
    }
    if (!bayBusy) {
      fx.bay("Free bay", "GENERAL");
    }

    exactlyOne(changesOf(fx.vehicle1, TUE_0900, 409), "not_bookable", reason);
  }

  @Test
  @DisplayName("D5-4/D5-5: lost race with nothing left -> not_bookable{SLOT_TAKEN_CONCURRENTLY} +1 and one conflict")
  void slotTakenConcurrently() throws Exception {
    fx.technician("Tech", fx.generalSkill);
    fx.bay("Bay", "GENERAL");
    attempts.beforeInsertDo((attempt, technicianId, bayId) -> {
      if (attempt == 1) {
        fx.confirmed(technicianId, bayId, fx.vehicle2, TUE_0900, TUE_1000);
      }
    });

    Map<String, Double> changes = changesOf(fx.vehicle1, TUE_0900, 409);

    // Which of the two constraints PostgreSQL reports first is not ours to choose; exactly one conflict is counted.
    String conflictKey = changes.containsKey(conflict("technician")) ? conflict("technician") : conflict("bay");
    assertThat(changes).containsExactlyInAnyOrderEntriesOf(Map.of(
        outcome("not_bookable", "SLOT_TAKEN_CONCURRENTLY"), 1.0, timer("not_bookable"), 1.0, conflictKey, 1.0));
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource({
      "NOT_FOUND,                 404",
      "START_TIME_NOT_ON_GRID,    400",
      "START_TIME_IN_PAST,        422",
      "START_TIME_BEYOND_HORIZON, 422",
      "OUTSIDE_OPENING_HOURS,     422"})
  @DisplayName("D5-4: a refusal inside book() other than 409 -> booking.outcome{rejected, the error code} +1")
  void rejected(String code, int status) throws Exception {
    fx.technician("Tech", fx.generalSkill);
    fx.bay("Bay", "GENERAL");
    Map<String, Double> before = snapshot();

    long dealership = "NOT_FOUND".equals(code) ? 999_999 : fx.london;
    String start = switch (code) {
      case "START_TIME_NOT_ON_GRID" -> "2027-01-05T09:07:00Z";
      case "START_TIME_IN_PAST" -> "2027-01-01T09:00:00Z";
      case "START_TIME_BEYOND_HORIZON" -> "2027-06-01T09:00:00Z";
      // Tuesday 20:00 London (UTC in January): closed.
      case "OUTSIDE_OPENING_HOURS" -> "2027-01-05T20:00:00Z";
      default -> TUE_0900;
    };
    book(fx.vehicle1, fx.oil, dealership, start)
        .andExpect(result -> assertThat(result.getResponse().getStatus()).isEqualTo(status));

    exactlyOne(delta(before, snapshot()), "rejected", code);
  }

  @Test
  @DisplayName("D5-4: an unexpected exception inside book() (500) -> booking.outcome{error,INTERNAL_ERROR} +1")
  void error() throws Exception {
    fx.technician("Tech", fx.generalSkill);
    fx.bay("Bay", "GENERAL");
    attempts.beforeInsertDo((attempt, technicianId, bayId) -> {
      throw new IllegalStateException("forced failure inside book()");
    });

    exactlyOne(changesOf(fx.vehicle1, TUE_0900, 500), "error", "INTERNAL_ERROR");
  }

  @Test
  @DisplayName("D5-4: a Spring MVC 400 (bad JSON) never enters book(): no booking meter moves")
  void springValidationNotCounted() throws Exception {
    Map<String, Double> before = snapshot();

    mvc.perform(post("/api/v1/appointments").contentType(MediaType.APPLICATION_JSON).content("{\"vehicleId\": 1"))
        .andExpect(result -> assertThat(result.getResponse().getStatus()).isEqualTo(400));
    postJson("{}").andExpect(result -> assertThat(result.getResponse().getStatus()).isEqualTo(400));

    assertThat(delta(before, snapshot())).isEmpty();
  }

  @Nested
  @DisplayName("D5-5: booking.conflict{resource}, one increment per conflict, retried or not")
  class Conflicts {

    /** Forces a conflict before attempt 1 by inserting a competing confirmed appointment (P-3). */
    void competeBeforeFirstAttempt(Consumer<long[]> insertCompeting) {
      attempts.beforeInsertDo((attempt, technicianId, bayId) -> {
        if (attempt == 1) {
          insertCompeting.accept(new long[] {technicianId, bayId});
        }
      });
    }

    @Test
    @DisplayName("D5-5: technician conflict -> conflict{technician} +1, replaced, confirmed +1")
    void technician() throws Exception {
      fx.technician("Tech 1", fx.generalSkill);
      fx.technician("Tech 2", fx.generalSkill);
      fx.bay("Bay 1", "GENERAL");
      long bay2 = fx.bay("Bay 2", "GENERAL");
      competeBeforeFirstAttempt(ids -> fx.confirmed(ids[0], bay2, fx.vehicle2, TUE_0900, TUE_1000));

      assertThat(changesOf(fx.vehicle1, TUE_0900, 201)).containsExactlyInAnyOrderEntriesOf(Map.of(
          conflict("technician"), 1.0, outcome("confirmed", "none"), 1.0, timer("confirmed"), 1.0));
    }

    @Test
    @DisplayName("D5-5: bay conflict -> conflict{bay} +1, replaced, confirmed +1")
    void bay() throws Exception {
      fx.technician("Tech 1", fx.generalSkill);
      long tech2 = fx.technician("Tech 2", fx.generalSkill);
      fx.bay("Bay 1", "GENERAL");
      fx.bay("Bay 2", "GENERAL");
      competeBeforeFirstAttempt(ids -> fx.confirmed(tech2, ids[1], fx.vehicle2, TUE_0900, TUE_1000));

      assertThat(changesOf(fx.vehicle1, TUE_0900, 201)).containsExactlyInAnyOrderEntriesOf(Map.of(
          conflict("bay"), 1.0, outcome("confirmed", "none"), 1.0, timer("confirmed"), 1.0));
    }

    @Test
    @DisplayName("D5-5: vehicle conflict (never retried) still counts: conflict{vehicle} +1, 409")
    void vehicle() throws Exception {
      fx.technician("Tech 1", fx.generalSkill);
      long tech2 = fx.technician("Tech 2", fx.generalSkill);
      fx.bay("Bay 1", "GENERAL");
      long bay2 = fx.bay("Bay 2", "GENERAL");
      competeBeforeFirstAttempt(ids -> fx.confirmed(tech2, bay2, fx.vehicle1, TUE_0900, TUE_1000));

      assertThat(changesOf(fx.vehicle1, TUE_0900, 409)).containsExactlyInAnyOrderEntriesOf(Map.of(
          conflict("vehicle"), 1.0, outcome("not_bookable", "VEHICLE_ALREADY_BOOKED"), 1.0,
          timer("not_bookable"), 1.0));
    }
  }

  @Test
  @DisplayName("D5-4/D5-5/D6-6: booking tag values never contain ids: only the documented bounded values (Phase 6: "
      + "result replayed)")
  void tagValuesAreBounded() throws Exception {
    fx.technician("Tech", fx.generalSkill);
    fx.bay("Bay", "GENERAL");
    book(fx.vehicle1, fx.oil, fx.london, TUE_0900);
    book(fx.vehicle1, fx.oil, fx.london, TUE_0900);
    book(fx.vehicle1, fx.oil, 999_999, TUE_0900);
    bookWithKey("metrics-key-1", fx.vehicle1, fx.oil, fx.london, "2027-01-05T11:00:00Z");
    bookWithKey("metrics-key-1", fx.vehicle1, fx.oil, fx.london, "2027-01-05T11:00:00Z");

    // Phase 6, D6-6 (changed on purpose): result gains `replayed`; the key itself never becomes a tag value.
    Pattern result = Pattern.compile("confirmed|replayed|not_bookable|rejected|error");
    Pattern reason = Pattern.compile("none|[A-Z_]+(\\+[A-Z_]+)*");
    Pattern resource = Pattern.compile("technician|bay|vehicle|deadlock");
    List<Meter> meters = registry.getMeters().stream().filter(m -> m.getId().getName().startsWith("booking.")).toList();
    assertThat(meters).isNotEmpty();
    for (Meter meter : meters) {
      for (Tag tag : meter.getId().getTags()) {
        Pattern allowed = switch (tag.getKey()) {
          case "result" -> result;
          case "reason" -> reason;
          case "resource" -> resource;
          default -> throw new AssertionError("unexpected tag " + tag + " on " + meter.getId());
        };
        assertThat(tag.getValue()).as(meter.getId().toString()).matches(allowed).doesNotContainPattern("[0-9]");
      }
    }
  }
}
