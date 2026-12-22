package vuluu.com.keyloopservicescheduler.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static vuluu.com.keyloopservicescheduler.common.error.ErrorCode.Category.BUSINESS_RULE;
import static vuluu.com.keyloopservicescheduler.common.error.ErrorCode.Category.CONFLICT;
import static vuluu.com.keyloopservicescheduler.common.error.ErrorCode.Category.CONFLICT_REASON;
import static vuluu.com.keyloopservicescheduler.common.error.ErrorCode.Category.INTERNAL;
import static vuluu.com.keyloopservicescheduler.common.error.ErrorCode.Category.NOT_FOUND;
import static vuluu.com.keyloopservicescheduler.common.error.ErrorCode.Category.UNAVAILABLE;
import static vuluu.com.keyloopservicescheduler.common.error.ErrorCode.Category.VALIDATION;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.transaction.CannotCreateTransactionException;
import vuluu.com.keyloopservicescheduler.common.error.ErrorCode.Category;

/** The single error catalogue (P-9, OQ-22): groups, statuses and message templates. */
class ErrorCodeTest {

  /**
   * The agreed classification. Adding or moving a code fails this test on purpose, so the change is reviewed here
   * and not only in the enum.
   */
  static final Map<Category, List<ErrorCode>> EXPECTED = Map.of(
      VALIDATION, List.of(ErrorCode.INVALID_REQUEST, ErrorCode.START_TIME_NOT_ON_GRID),
      NOT_FOUND, List.of(ErrorCode.NOT_FOUND),
      CONFLICT, List.of(ErrorCode.NOT_BOOKABLE, ErrorCode.APPOINTMENT_ALREADY_CANCELLED),
      CONFLICT_REASON, List.of(ErrorCode.NO_QUALIFIED_TECHNICIAN_AVAILABLE, ErrorCode.NO_BAY_AVAILABLE,
          ErrorCode.VEHICLE_ALREADY_BOOKED, ErrorCode.SLOT_TAKEN_CONCURRENTLY),
      BUSINESS_RULE, List.of(ErrorCode.START_TIME_IN_PAST, ErrorCode.START_TIME_BEYOND_HORIZON,
          ErrorCode.OUTSIDE_OPENING_HOURS, ErrorCode.APPOINTMENT_ALREADY_STARTED,
          // Phase 6, T6.2/D6-5: approved by the tech lead 2026-12-22.
          ErrorCode.IDEMPOTENCY_KEY_REUSED),
      INTERNAL, List.of(ErrorCode.INTERNAL_ERROR),
      UNAVAILABLE, List.of(ErrorCode.SERVICE_UNAVAILABLE));

  @Test
  @DisplayName("P-9/OQ-22: every code is in exactly the agreed group")
  void classification() {
    Map<Category, List<ErrorCode>> actual = Arrays.stream(ErrorCode.values())
        .collect(Collectors.groupingBy(ErrorCode::category, () -> new EnumMap<>(Category.class),
            Collectors.toList()));
    assertThat(actual).containsExactlyInAnyOrderEntriesOf(EXPECTED);
  }

  @Test
  @DisplayName("OQ-22/D5-11: the HTTP status comes from the group (400/404/409/422/500/503)")
  void statusByGroup() {
    assertThat(VALIDATION.status()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(NOT_FOUND.status()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(CONFLICT.status()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(CONFLICT_REASON.status()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(BUSINESS_RULE.status()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
    assertThat(INTERNAL.status()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    assertThat(UNAVAILABLE.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    for (ErrorCode code : ErrorCode.values()) {
      assertThat(code.status()).as(code.name()).isEqualTo(code.category().status());
    }
  }

  @ParameterizedTest
  @EnumSource(ErrorCode.class)
  @DisplayName("P-9: every code has a message template, and isReason() matches CONFLICT_REASON")
  void templateAndReasonFlag(ErrorCode code) {
    assertThat(code.template()).isNotBlank();
    assertThat(code.isReason()).isEqualTo(code.category() == CONFLICT_REASON);
  }

  @Test
  @DisplayName("P-9: the wrong number of message arguments is refused (programming error, not a silent '%s')")
  void wrongArgumentCount() {
    assertThatThrownBy(() -> ErrorCode.START_TIME_IN_PAST.format("extra"))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("expects 0");
    assertThatThrownBy(() -> ErrorCode.OUTSIDE_OPENING_HOURS.format("only one"))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("expects 3");
  }

  @Test
  @DisplayName("OQ-22: the formatted messages are exactly the texts the API returned before the move (no API change)")
  void messagesUnchanged() {
    ZoneId london = ZoneId.of("Europe/London");
    assertThat(ErrorCode.START_TIME_NOT_ON_GRID.format(15, LocalDateTime.parse("2027-01-05T09:10"), london))
        .isEqualTo("startTime must be on a 15-minute boundary in the dealership's local time "
            + "(was 2027-01-05T09:10 Europe/London)");
    assertThat(ErrorCode.START_TIME_IN_PAST.format()).isEqualTo("startTime must be in the future");
    assertThat(ErrorCode.START_TIME_BEYOND_HORIZON.format(90)).isEqualTo("startTime must be at most 90 days ahead");
    assertThat(ErrorCode.OUTSIDE_OPENING_HOURS.format(LocalDateTime.parse("2027-01-09T09:00"),
        LocalDateTime.parse("2027-01-09T10:00"), london))
        .isEqualTo("The appointment (2027-01-09T09:00 to 2027-01-09T10:00 Europe/London) must fit inside one "
            + "opening interval of the dealership");
    assertThat(ErrorCode.NOT_FOUND.format(Resource.SERVICE_TYPE, 999L)).isEqualTo("Service type 999 does not exist");
    assertThat(ErrorCode.NOT_BOOKABLE.format(List.of(ErrorCode.VEHICLE_ALREADY_BOOKED)))
        .isEqualTo("The requested slot cannot be booked: [VEHICLE_ALREADY_BOOKED]");
    assertThat(ErrorCode.INVALID_REQUEST.format(ErrorCode.REASON_MISSING_BODY))
        .isEqualTo("Malformed request body: request body is missing or unreadable");
    assertThat(ErrorCode.INTERNAL_ERROR.format()).isEqualTo("Unexpected error");
  }

  @Test
  @DisplayName("OQ-6: a 409 reason can never be the top-level code of a BusinessException")
  void reasonIsNotTopLevel() {
    assertThatThrownBy(() -> new BusinessException(ErrorCode.NO_BAY_AVAILABLE))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  @DisplayName("OQ-6: NOT_BOOKABLE needs at least one reason, and only CONFLICT_REASON codes")
  void notBookableNeedsReasons() {
    assertThatThrownBy(() -> BusinessException.notBookable(List.of(), null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> BusinessException.notBookable(List.of(ErrorCode.START_TIME_IN_PAST), null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  @DisplayName("REQ-1.3: Resource labels used in NOT_FOUND messages")
  void resourceLabels() {
    assertThat(Arrays.stream(Resource.values()).map(Resource::toString))
        .containsExactly("Dealership", "Service type", "Vehicle", "Appointment");
  }

  @Test
  @DisplayName("OQ-18/T6.2/D6-5: IDEMPOTENCY_KEY_REUSED is 422 without arguments; a bad key is INVALID_REQUEST with a "
      + "catalogue reason that does not echo the key")
  void idempotencyCodes() {
    assertThat(ErrorCode.IDEMPOTENCY_KEY_REUSED.status()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
    assertThat(ErrorCode.IDEMPOTENCY_KEY_REUSED.argumentCount()).isZero();
    assertThat(ErrorCode.IDEMPOTENCY_KEY_REUSED.format())
        .isEqualTo("The Idempotency-Key was already used with a different request");
    assertThat(ErrorCode.INVALID_REQUEST.format(ErrorCode.REASON_INVALID_IDEMPOTENCY_KEY))
        .isEqualTo("Malformed request body: header Idempotency-Key must be 1 to 64 characters, each a letter, a digit "
            + "or '-'");
  }

  @Test
  @DisplayName("OQ-19/T4.1: cancel codes: already cancelled is 409, already started is 422, catalogue messages")
  void cancelCodes() {
    assertThat(ErrorCode.APPOINTMENT_ALREADY_CANCELLED.status()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(ErrorCode.APPOINTMENT_ALREADY_STARTED.status()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
    assertThat(ErrorCode.APPOINTMENT_ALREADY_CANCELLED.format(7L)).isEqualTo("Appointment 7 is already cancelled");
    assertThat(ErrorCode.APPOINTMENT_ALREADY_STARTED.format(7L, java.time.Instant.parse("2027-01-05T09:00:00Z")))
        .isEqualTo("Appointment 7 has already started (start 2027-01-05T09:00:00Z)");
  }

  @Test
  @DisplayName("D5-11: temporary infrastructure failures -> SERVICE_UNAVAILABLE (503), subclasses included")
  void temporaryFailuresAreUnavailable() {
    List<Throwable> temporary = List.of(
        new DataAccessResourceFailureException("db down"),
        new CannotGetJdbcConnectionException("no connection"),
        new TransientDataAccessResourceException("resource busy"),
        new QueryTimeoutException("statement timeout"),
        new CannotCreateTransactionException("cannot open transaction"));
    assertThat(temporary).allSatisfy(e -> assertThat(ErrorCode.forUnexpected(e))
        .as(e.getClass().getSimpleName()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE));
  }

  @Test
  @DisplayName("D5-11: anything else -> INTERNAL_ERROR (500): bugs, constraint violations, lock failures")
  void otherFailuresAreInternal() {
    List<Throwable> internal = List.of(
        new IllegalStateException("bug"),
        new NullPointerException(),
        new DataIntegrityViolationException("not one of our constraints"),
        new CannotAcquireLockException("lock"));
    assertThat(internal).allSatisfy(e ->
        assertThat(ErrorCode.forUnexpected(e)).as(e.getClass().getSimpleName()).isEqualTo(ErrorCode.INTERNAL_ERROR));
  }
}
