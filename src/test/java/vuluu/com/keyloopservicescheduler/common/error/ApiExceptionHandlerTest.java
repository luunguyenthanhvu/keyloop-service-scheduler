package vuluu.com.keyloopservicescheduler.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import vuluu.com.keyloopservicescheduler.common.web.dto.StartTimeResponse;

/** The single error mapper (OQ-22, P-9): RFC 9457 ProblemDetail with a {@code code}, and no internal details leak. */
class ApiExceptionHandlerTest {

  final ApiExceptionHandler handler = new ApiExceptionHandler();
  final WebRequest request = new ServletWebRequest(new MockHttpServletRequest("POST", "/api/v1/appointments"));

  @Nested
  @DisplayName("OQ-22/P-9: BusinessException -> ProblemDetail")
  class Business {

    @Test
    @DisplayName("OQ-6/OQ-20: 409 NOT_BOOKABLE carries every reason and conflictingAppointmentId")
    void notBookableWithVehicleConflict() {
      ResponseEntity<ProblemDetail> r = handler.handleBusiness(BusinessException.notBookable(
          List.of(ErrorCode.NO_BAY_AVAILABLE, ErrorCode.VEHICLE_ALREADY_BOOKED), 42L));

      assertThat(r.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
      ProblemDetail p = r.getBody();
      assertThat(p.getStatus()).isEqualTo(409);
      assertThat(p.getProperties())
          .containsEntry("code", "NOT_BOOKABLE")
          .containsEntry("reasons", List.of("NO_BAY_AVAILABLE", "VEHICLE_ALREADY_BOOKED"))
          .containsEntry("conflictingAppointmentId", 42L);
    }

    @Test
    @DisplayName("OQ-20: no vehicle conflict -> no conflictingAppointmentId property")
    void notBookableWithoutVehicleConflict() {
      ProblemDetail p = handler.handleBusiness(
          BusinessException.notBookable(List.of(ErrorCode.NO_QUALIFIED_TECHNICIAN_AVAILABLE), null)).getBody();

      assertThat(p.getProperties())
          .containsEntry("reasons", List.of("NO_QUALIFIED_TECHNICIAN_AVAILABLE"))
          .doesNotContainKey("conflictingAppointmentId");
    }

    @Test
    @DisplayName("OQ-6/T4.4/D4-5: suggestions are rendered as given, keeping every other 409 property")
    void notBookableWithSuggestions() {
      List<StartTimeResponse> suggestions = List.of(new StartTimeResponse(
          Instant.parse("2027-01-05T10:00:00Z"), Instant.parse("2027-01-05T11:00:00Z"),
          OffsetDateTime.parse("2027-01-05T10:00Z"), OffsetDateTime.parse("2027-01-05T11:00Z")));
      ProblemDetail p = handler.handleBusiness(BusinessException.notBookable(
          List.of(ErrorCode.VEHICLE_ALREADY_BOOKED), 42L).withSuggestedStartTimes(suggestions)).getBody();

      assertThat(p.getProperties())
          .containsEntry("code", "NOT_BOOKABLE")
          .containsEntry("reasons", List.of("VEHICLE_ALREADY_BOOKED"))
          .containsEntry("conflictingAppointmentId", 42L)
          .containsEntry("suggestedStartTimes", suggestions);
    }

    @Test
    @DisplayName("D4-5: nothing found -> suggestedStartTimes is [], never absent")
    void notBookableWithNoSuggestions() {
      ProblemDetail p = handler.handleBusiness(BusinessException.notBookable(
          List.of(ErrorCode.NO_BAY_AVAILABLE), null).withSuggestedStartTimes(List.of())).getBody();

      assertThat(p.getProperties()).containsEntry("suggestedStartTimes", List.of());
    }

    @Test
    @DisplayName("D4-5: only NOT_BOOKABLE may carry suggestions; a 422 or 404 has no suggestedStartTimes property")
    void suggestionsOnlyOnNotBookable() {
      assertThatThrownBy(() -> new BusinessException(ErrorCode.START_TIME_IN_PAST).withSuggestedStartTimes(List.of()))
          .isInstanceOf(IllegalArgumentException.class);
      assertThat(handler.handleBusiness(new BusinessException(ErrorCode.START_TIME_IN_PAST)).getBody().getProperties())
          .doesNotContainKey("suggestedStartTimes");
    }

    @Test
    @DisplayName("OQ-22/OQ-21: a 422 rule error has its own code, the catalogue message and no reasons[]")
    void ruleError() {
      ResponseEntity<ProblemDetail> r = handler.handleBusiness(new BusinessException(ErrorCode.START_TIME_IN_PAST));

      assertThat(r.getStatusCode().value()).isEqualTo(422);
      assertThat(r.getBody().getDetail()).isEqualTo("startTime must be in the future");
      assertThat(r.getBody().getProperties())
          .containsEntry("code", "START_TIME_IN_PAST")
          .doesNotContainKey("reasons");
    }

    @Test
    @DisplayName("REQ-1.3: notFound -> 404 NOT_FOUND naming the missing reference")
    void notFound() {
      ResponseEntity<ProblemDetail> r = handler.handleBusiness(BusinessException.notFound(Resource.VEHICLE, 7));

      assertThat(r.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
      assertThat(r.getBody().getDetail()).isEqualTo("Vehicle 7 does not exist");
      assertThat(r.getBody().getProperties()).containsEntry("code", "NOT_FOUND");
    }
  }

  @Test
  @DisplayName("OQ-22: unexpected exception -> 500 INTERNAL_ERROR; its message is never echoed")
  void unexpected() {
    ResponseEntity<ProblemDetail> r = handler.handleUnexpected(
        new IllegalStateException("password=secret at vuluu.com.Internal"));

    assertThat(r.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    assertThat(r.getBody().getDetail()).isEqualTo("Unexpected error");
    assertThat(r.getBody().getProperties()).containsEntry("code", "INTERNAL_ERROR");
    assertThat(r.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isNull();
  }

  @Test
  @DisplayName("D5-11: database unreachable -> 503 SERVICE_UNAVAILABLE + Retry-After; the cause is never echoed")
  void databaseUnavailable() {
    ResponseEntity<ProblemDetail> r = handler.handleUnexpected(
        new DataAccessResourceFailureException("Connection to db:5432 refused, user=scheduler"));

    assertThat(r.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    assertThat(r.getHeaders().getFirst(HttpHeaders.RETRY_AFTER))
        .isEqualTo(String.valueOf(ApiExceptionHandler.RETRY_AFTER_SECONDS));
    assertThat(r.getBody().getDetail()).isEqualTo("The service is temporarily unavailable; retry later");
    assertThat(r.getBody().getProperties()).containsEntry("code", "SERVICE_UNAVAILABLE");
    assertThat(r.getBody().toString()).doesNotContain("5432").doesNotContain("scheduler");
  }

  @Test
  @DisplayName("D5-11: no transaction could be opened -> 503 SERVICE_UNAVAILABLE")
  void transactionUnavailable() {
    ResponseEntity<ProblemDetail> r = handler.handleUnexpected(new CannotCreateTransactionException("pool exhausted"));

    assertThat(r.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    assertThat(r.getBody().getProperties()).containsEntry("code", "SERVICE_UNAVAILABLE");
  }

  @Nested
  @DisplayName("OQ-22: Spring MVC errors get a code")
  class SpringErrors {

    @Test
    @DisplayName("REQ-1.2: bean validation -> 400 INVALID_REQUEST, every field error, sorted")
    void validation() throws Exception {
      BeanPropertyBindingResult errors = new BeanPropertyBindingResult(new Object(), "request");
      errors.addError(new FieldError("request", "vehicleId", "must not be null"));
      errors.addError(new FieldError("request", "dealershipId", "must be greater than 0"));
      MethodParameter parameter = new MethodParameter(
          ApiExceptionHandlerTest.class.getDeclaredMethod("endpoint", String.class), 0);

      ProblemDetail p = problem(new MethodArgumentNotValidException(parameter, errors));

      assertThat(p.getStatus()).isEqualTo(400);
      assertThat(p.getDetail()).isEqualTo("dealershipId must be greater than 0; vehicleId must not be null");
      assertThat(p.getProperties()).containsEntry("code", "INVALID_REQUEST");
    }

    @Test
    @DisplayName("OQ-22: 405 is a client error -> INVALID_REQUEST")
    void methodNotAllowed() throws Exception {
      ProblemDetail p = problem(new HttpRequestMethodNotSupportedException("DELETE"));

      assertThat(p.getStatus()).isEqualTo(405);
      assertThat(p.getProperties()).containsEntry("code", "INVALID_REQUEST");
    }
  }

  @Nested
  @DisplayName("OQ-22/REQ-1.2: unreadable body -> useful reason, no internal names (review 2026-12-21)")
  class UnreadableBody {

    @Test
    @DisplayName("OQ-22: missing body - Spring's text holds the controller signature -> fixed text")
    void missingBodyDoesNotLeakSignature() throws Exception {
      ProblemDetail p = problem(unreadable(
          "Required request body is missing: public org.springframework.http.ResponseEntity<vuluu.com"
              + ".keyloopservicescheduler.booking.web.dto.AppointmentResponse> vuluu.com.keyloopservicescheduler"
              + ".booking.web.AppointmentController.create(CreateAppointmentRequest)", null));

      assertThat(p.getStatus()).isEqualTo(400);
      assertThat(p.getDetail()).isEqualTo("Malformed request body: request body is missing or unreadable");
      assertThat(p.getProperties()).containsEntry("code", "INVALID_REQUEST");
    }

    @Test
    @DisplayName("OQ-4: unknown field -> parser reason kept, '(class ...)' removed, first line only")
    void unknownFieldReasonKept() throws Exception {
      ProblemDetail p = problem(unreadable("JSON parse error", new IllegalArgumentException(
          "Unrecognized property \"endTime\" (class vuluu.com.keyloopservicescheduler.booking.web.dto"
              + ".CreateAppointmentRequest), not marked as ignorable\n at [Source: REDACTED; line: 1]")));

      assertThat(p.getDetail())
          .isEqualTo("Malformed request body: Unrecognized property \"endTime\", not marked as ignorable");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "Cannot deserialize value of type `vuluu.com.keyloopservicescheduler.booking.web.dto.CreateAppointmentRequest`"
            + " from Array value",
        "Cannot deserialize value of type `java.lang.Long` from String \"abc\"",
        "Problem in org.springframework.http.converter.SomeConverter"
    })
    @DisplayName("OQ-22: fully qualified type names are shortened to the simple name (no package leaks)")
    void qualifiedNamesShortened(String message) throws Exception {
      ProblemDetail p = problem(unreadable("JSON parse error", new IllegalArgumentException(message)));

      assertThat(p.getDetail())
          .startsWith("Malformed request body: ")
          .doesNotContain("vuluu")
          .doesNotContain("org.springframework")
          .doesNotContain("java.lang");
    }

    @Test
    @DisplayName("OQ-22: array instead of object -> names the simple type only")
    void simpleNameKept() throws Exception {
      ProblemDetail p = problem(unreadable("JSON parse error", new IllegalArgumentException(
          "Cannot deserialize value of type `vuluu.com.keyloopservicescheduler.booking.web.dto"
              + ".CreateAppointmentRequest` from Array value")));

      assertThat(p.getDetail()).isEqualTo(
          "Malformed request body: Cannot deserialize value of type `CreateAppointmentRequest` from Array value");
    }

    @Test
    @DisplayName("OQ-22: a very long parser message is cut to 300 characters")
    void truncated() throws Exception {
      ProblemDetail p = problem(unreadable("JSON parse error", new IllegalArgumentException("x".repeat(1000))));

      assertThat(p.getDetail()).hasSize("Malformed request body: ".length() + 300);
    }
  }

  // ---------------------------------------------------------------------------------------------

  private ProblemDetail problem(Exception e) throws Exception {
    ResponseEntity<Object> response = handler.handleException(e, request);
    assertThat(response).isNotNull();
    return (ProblemDetail) response.getBody();
  }

  private static HttpMessageNotReadableException unreadable(String message, Throwable cause) {
    MockHttpInputMessage input = new MockHttpInputMessage(new byte[0]);
    return cause == null
        ? new HttpMessageNotReadableException(message, input)
        : new HttpMessageNotReadableException(message, cause, input);
  }

  @SuppressWarnings("unused")
  private void endpoint(String body) {
  }
}
