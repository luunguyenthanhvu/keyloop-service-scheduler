package vuluu.com.keyloopservicescheduler.common.error;

import java.util.List;
import java.util.Locale;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.CannotCreateTransactionException;

/**
 * THE single catalogue of errors (P-9, OQ-6, OQ-20, OQ-22): every machine-readable code the API returns, its
 * {@link Category} (which gives the HTTP status) and its message template. No other class writes an error message:
 * callers pass the code and the template arguments ({@code new BusinessException(code, args...)}); checked by
 * {@code ErrorCodeTest}.
 *
 * <p>Codes are added in the phase that first returns them (cancel codes: Phase 4, OQ-19; SERVICE_UNAVAILABLE:
 * Phase 5 review, D5-11).
 *
 * <p>Exceptions that are not a {@link BusinessException} are classified in one place too: {@link #forUnexpected}.
 */
public enum ErrorCode {

  // ---- VALIDATION (400): the request itself is malformed ------------------------------------------------------
  /** Body unreadable, wrong type, missing field, unknown field (OQ-4), no offset (OQ-1). Arg: the reason. */
  INVALID_REQUEST(Category.VALIDATION, "Malformed request body: %s"),
  /** BR-3 (OQ-5). Args: grid minutes, local start, zone. */
  START_TIME_NOT_ON_GRID(Category.VALIDATION,
      "startTime must be on a %d-minute boundary in the dealership's local time (was %s %s)"),

  // ---- NOT_FOUND (404): an unknown reference (REQ-1.3) --------------------------------------------------------
  /** Args: the {@link Resource} and its id. */
  NOT_FOUND(Category.NOT_FOUND, "%s %d does not exist"),

  // ---- CONFLICT (409): well-formed and allowed, but no resources ----------------------------------------------
  /** The top-level 409 code; every applicable reason goes in {@code reasons[]} (OQ-6). Arg: the reasons. */
  NOT_BOOKABLE(Category.CONFLICT, "The requested slot cannot be booked: %s"),
  /** OQ-19, T4.1: cancelling an appointment that is already CANCELLED. Arg: the appointment id. */
  APPOINTMENT_ALREADY_CANCELLED(Category.CONFLICT, "Appointment %d is already cancelled"),

  // ---- CONFLICT_REASON: only inside NOT_BOOKABLE.reasons[], never a top-level code ----------------------------
  /** REQ-2.3, REQ-2.4. */
  NO_QUALIFIED_TECHNICIAN_AVAILABLE(Category.CONFLICT_REASON,
      "No technician with the required skill is free for the whole interval"),
  /** REQ-2.2, OQ-10. */
  NO_BAY_AVAILABLE(Category.CONFLICT_REASON, "No bay of the required type is free for the whole interval"),
  /** OQ-20; comes with {@code conflictingAppointmentId}. */
  VEHICLE_ALREADY_BOOKED(Category.CONFLICT_REASON, "The vehicle already has an overlapping confirmed appointment"),
  /** OQ-6, OQ-17: lost the race at insert time and no replacement was left or all attempts were used (T3.3, D3-4). */
  SLOT_TAKEN_CONCURRENTLY(Category.CONFLICT_REASON,
      "The slot was taken by a concurrent booking and no other qualified technician or bay was free"),

  // ---- BUSINESS_RULE (422): well-formed but breaks a business rule --------------------------------------------
  /** BR-5 (OQ-21, G1). */
  START_TIME_IN_PAST(Category.BUSINESS_RULE, "startTime must be in the future"),
  /** BR-5 (OQ-21, G2). Arg: the horizon in days. */
  START_TIME_BEYOND_HORIZON(Category.BUSINESS_RULE, "startTime must be at most %d days ahead"),
  /** BR-6 (OQ-3). Args: local start, local end, zone. */
  OUTSIDE_OPENING_HOURS(Category.BUSINESS_RULE,
      "The appointment (%s to %s %s) must fit inside one opening interval of the dealership"),
  /** OQ-19, T4.1: cancel when {@code now >= startAt} (injected Clock). Args: the appointment id, its UTC start. */
  APPOINTMENT_ALREADY_STARTED(Category.BUSINESS_RULE, "Appointment %d has already started (start %s)"),
  /**
   * OQ-18, T6.2, D6-5 (tech lead approved 2026-12-22): the Idempotency-Key was first used with a different request
   * (canonical hash of the four fields). No args: neither the key nor the body is echoed.
   */
  IDEMPOTENCY_KEY_REUSED(Category.BUSINESS_RULE, "The Idempotency-Key was already used with a different request"),

  // ---- INTERNAL (500) -----------------------------------------------------------------------------------------
  /** Anything unexpected; the cause is logged, never returned. */
  INTERNAL_ERROR(Category.INTERNAL, "Unexpected error"),

  // ---- UNAVAILABLE (503): a temporary infrastructure failure; the client may retry -----------------------------
  /** D5-11: the database could not be reached, a transaction could not start, or a query timed out. */
  SERVICE_UNAVAILABLE(Category.UNAVAILABLE, "The service is temporarily unavailable; retry later");

  /**
   * D5-11: the exceptions that mean "temporarily unavailable, retry later" rather than a bug. Spring translates
   * driver and Hibernate errors into these types, so the list does not depend on the database.
   */
  private static final List<Class<? extends Throwable>> TEMPORARY_FAILURES = List.of(
      DataAccessResourceFailureException.class,
      TransientDataAccessResourceException.class,
      QueryTimeoutException.class,
      CannotCreateTransactionException.class);

  /**
   * The code for an exception that is not a {@link BusinessException} (D5-11): {@link #SERVICE_UNAVAILABLE} for a
   * temporary infrastructure failure, otherwise {@link #INTERNAL_ERROR}. The one place that decides this: the error
   * handler (HTTP status) and the booking telemetry (metric tag) both call it, so they never disagree.
   */
  public static ErrorCode forUnexpected(Throwable e) {
    return TEMPORARY_FAILURES.stream().anyMatch(type -> type.isInstance(e)) ? SERVICE_UNAVAILABLE : INTERNAL_ERROR;
  }

  /** Reason used with {@link #INVALID_REQUEST} when there is no body (Spring's own text would leak internals). */
  public static final String REASON_MISSING_BODY = "request body is missing or unreadable";

  /**
   * Reason used with {@link #INVALID_REQUEST} for a malformed {@code Idempotency-Key} header (OQ-18, D6-4, D6-10): the
   * same format as {@code X-Request-Id}. The value itself is never echoed. The detail therefore reads "Malformed request
   * body: header Idempotency-Key ...": the INVALID_REQUEST template is unchanged on purpose (rewording it would change
   * every existing 400 detail), accepted by the tech lead 2026-12-22.
   */
  public static final String REASON_INVALID_IDEMPOTENCY_KEY =
      "header Idempotency-Key must be 1 to 64 characters, each a letter, a digit or '-'";

  /** The error groups. The HTTP status belongs to the group, not to each code. */
  public enum Category {
    VALIDATION(HttpStatus.BAD_REQUEST),
    NOT_FOUND(HttpStatus.NOT_FOUND),
    CONFLICT(HttpStatus.CONFLICT),
    CONFLICT_REASON(HttpStatus.CONFLICT),
    BUSINESS_RULE(HttpStatus.UNPROCESSABLE_CONTENT),
    INTERNAL(HttpStatus.INTERNAL_SERVER_ERROR),
    UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE);

    private final HttpStatus status;

    Category(HttpStatus status) {
      this.status = status;
    }

    public HttpStatus status() {
      return status;
    }
  }

  private final Category category;
  private final String template;
  private final int argumentCount;

  ErrorCode(Category category, String template) {
    this.category = category;
    this.template = template;
    this.argumentCount = countPlaceholders(template);
  }

  /** Counts {@code %s} and {@code %d}. A static method, because an enum constructor cannot read static fields. */
  private static int countPlaceholders(String template) {
    int count = 0;
    for (int i = 0; i < template.length() - 1; i++) {
      if (template.charAt(i) == '%' && (template.charAt(i + 1) == 's' || template.charAt(i + 1) == 'd')) {
        count++;
      }
    }
    return count;
  }

  public Category category() {
    return category;
  }

  public HttpStatus status() {
    return category.status();
  }

  /** True for codes that appear only in {@code reasons[]} of a NOT_BOOKABLE response. */
  public boolean isReason() {
    return category == Category.CONFLICT_REASON;
  }

  public String template() {
    return template;
  }

  public int argumentCount() {
    return argumentCount;
  }

  /** The message with its arguments filled in; the wrong number of arguments is a programming error. */
  public String format(Object... args) {
    if (args.length != argumentCount) {
      throw new IllegalArgumentException(
          name() + " expects " + argumentCount + " argument(s), got " + args.length);
    }
    return String.format(Locale.ROOT, template, args);
  }
}
