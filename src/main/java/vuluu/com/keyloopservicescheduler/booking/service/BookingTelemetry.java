package vuluu.com.keyloopservicescheduler.booking.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.stereotype.Component;
import vuluu.com.keyloopservicescheduler.common.error.ErrorCode;

/**
 * Booking log lines and metrics (OQ-24, T5.2, T5.3, D5-3..D5-5). Lives in booking/service, not in
 * common/observability, because it knows booking outcomes and common must not depend on a feature. Deliberately not
 * the {@link BookingAttemptListener} test seam: tests replace that one, and telemetry must keep working in tests.
 *
 * <p><b>Scope (D5-4):</b> {@value #OUTCOME} and {@value #DURATION} count calls that enter
 * {@link BookingService#book}. Spring MVC's own 400s (bean validation, unreadable body, unknown field) are refused
 * before the service and appear only in {@code http.server.requests}.
 *
 * <p><b>Log lines:</b> exactly one INFO line per booking outcome, one per conflict (lost race) and one per cancel
 * outcome. Each line has a readable message and the same values as SLF4J key-value pairs, which the {@code json}
 * profile writes as JSON fields next to the MDC {@code requestId} (P-6). Ids only: never a VIN, customer name, email or
 * phone, and never a whole response record (it contains the VIN).
 *
 * <p><b>Tags are bounded:</b> no ids, only the values listed on each meter.
 */
@Component
@RequiredArgsConstructor
public class BookingTelemetry {

  private static final Logger log = LoggerFactory.getLogger(BookingTelemetry.class);

  /**
   * Counter, one increment per {@link BookingService#book} call (D5-4). {@code result}: confirmed, not_bookable,
   * rejected, error. {@code reason}: {@code none} (confirmed); the 409 reasons joined with {@code +} in the fixed
   * {@link AvailabilityResult#reasons()} order (not_bookable, 8 values); the error code (rejected: NOT_FOUND,
   * START_TIME_NOT_ON_GRID, START_TIME_IN_PAST, START_TIME_BEYOND_HORIZON, OUTSIDE_OPENING_HOURS); INTERNAL_ERROR
   * (error).
   */
  public static final String OUTCOME = "booking.outcome";
  /** Timer around the whole {@link BookingService#book} call, 409 suggestions included; tag {@code result} (D5-5). */
  public static final String DURATION = "booking.duration";
  /**
   * Counter, one increment per conflict at insert time (a lost race), whether or not it leads to a retry: a vehicle
   * conflict and the conflict that ends in give-up are counted too (D5-5, renamed from booking.retry by the tech lead,
   * 2026-12-22). {@code resource}: technician, bay, vehicle, deadlock.
   */
  public static final String CONFLICT = "booking.conflict";

  static final String NONE = "none";

  private final MeterRegistry registry;

  /** What the insert loop did after a conflict (D5-3). */
  public enum ConflictAction {
    /** A free technician or bay replaced the clashing one; next attempt follows. */
    REPLACED,
    /** Deadlock (D3-2): next attempt with the same technician and bay. */
    RETRY_SAME,
    /** Vehicle conflict, nothing free, or no attempt left: the request ends with 409. */
    GAVE_UP
  }

  /**
   * The outcome of one {@link BookingService#book} call. {@code result} and {@code reason} are the meter tags;
   * {@code fields} are logged only (ids and codes, never personal data).
   */
  public record Outcome(String result, String reason, Map<String, Object> fields) {

    public static Outcome confirmed(long appointmentId, long technicianId, long bayId, int attempts) {
      Map<String, Object> fields = new LinkedHashMap<>();
      fields.put("appointmentId", appointmentId);
      fields.put("technicianId", technicianId);
      fields.put("bayId", bayId);
      fields.put("attempts", attempts);
      return new Outcome("confirmed", NONE, fields);
    }

    public static Outcome notBookable(List<ErrorCode> reasons, Long conflictingAppointmentId) {
      Map<String, Object> fields = new LinkedHashMap<>();
      fields.put("code", ErrorCode.NOT_BOOKABLE.name());
      fields.put("reasons", reasons.stream().map(Enum::name).collect(Collectors.joining(",")));
      if (conflictingAppointmentId != null) {
        fields.put("conflictingAppointmentId", conflictingAppointmentId);
      }
      return new Outcome("not_bookable", reasons.stream().map(Enum::name).collect(Collectors.joining("+")), fields);
    }

    public static Outcome rejected(ErrorCode code) {
      Map<String, Object> fields = new LinkedHashMap<>();
      fields.put("code", code.name());
      return new Outcome("rejected", code.name(), fields);
    }

    /** Anything unexpected (500); the cause is logged once by ApiExceptionHandler. */
    public static Outcome error() {
      Map<String, Object> fields = new LinkedHashMap<>();
      fields.put("code", ErrorCode.INTERNAL_ERROR.name());
      return new Outcome("error", ErrorCode.INTERNAL_ERROR.name(), fields);
    }
  }

  /** Starts the {@value #DURATION} timer for one call. */
  public Timer.Sample start() {
    return Timer.start(registry);
  }

  /** Records one booking outcome: the counter, the timer and one INFO line. Called once per call, from finally. */
  public void record(Timer.Sample sample, Outcome outcome) {
    sample.stop(Timer.builder(DURATION)
        .description("Duration of a booking request inside BookingService.book, 409 suggestions included")
        .tag("result", outcome.result())
        .publishPercentileHistogram()
        .register(registry));
    Counter.builder(OUTCOME)
        .description("Booking requests that entered BookingService.book, by result and reason")
        .tag("result", outcome.result())
        .tag("reason", outcome.reason())
        .register(registry)
        .increment();
    Map<String, Object> fields = new LinkedHashMap<>();
    fields.put("outcome", outcome.result());
    fields.putAll(outcome.fields());
    info("Booking " + outcome.result(), fields);
  }

  /** One conflict at insert time (F1.8a): the counter and one INFO line with the action taken. */
  public void conflict(int attempt, ResourceClash clash, ConflictAction action, Long replacementId) {
    Counter.builder(CONFLICT)
        .description("Conflicts at insert time (lost races), whether or not they were retried")
        .tag("resource", clash.name().toLowerCase(Locale.ROOT))
        .register(registry)
        .increment();
    Map<String, Object> fields = new LinkedHashMap<>();
    fields.put("outcome", "conflict");
    fields.put("attempt", attempt);
    fields.put("clash", clash.name());
    fields.put("action", action.name().toLowerCase(Locale.ROOT));
    if (replacementId != null) {
      fields.put("replacementId", replacementId);
    }
    info("Booking conflict", fields);
  }

  /** Cancel succeeded (F3). No meter: http.server.requests covers cancel (D5-5). */
  public void cancelled(long appointmentId) {
    Map<String, Object> fields = new LinkedHashMap<>();
    fields.put("outcome", "cancelled");
    fields.put("appointmentId", appointmentId);
    info("Cancel cancelled", fields);
  }

  /** Cancel refused (404/409/422) or failed (500, code INTERNAL_ERROR). */
  public void cancelRefused(long appointmentId, ErrorCode code) {
    Map<String, Object> fields = new LinkedHashMap<>();
    fields.put("outcome", code == ErrorCode.INTERNAL_ERROR ? "cancel_error" : "cancel_refused");
    fields.put("appointmentId", appointmentId);
    fields.put("code", code.name());
    info(code == ErrorCode.INTERNAL_ERROR ? "Cancel failed" : "Cancel refused", fields);
  }

  /**
   * One INFO line: the readable message lists the fields as {@code key=value} (local runs, plain console), and every
   * field is also a key-value pair (JSON field under the {@code json} profile).
   */
  private static void info(String text, Map<String, Object> fields) {
    LoggingEventBuilder event = log.atInfo();
    StringBuilder message = new StringBuilder(text);
    fields.forEach((key, value) -> {
      if (!"outcome".equals(key)) {
        message.append(' ').append(key).append('=').append(value);
      }
      event.addKeyValue(key, value);
    });
    event.log(message.toString());
  }
}
