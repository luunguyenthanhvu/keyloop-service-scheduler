package vuluu.com.keyloopservicescheduler.common.error;

import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import vuluu.com.keyloopservicescheduler.common.observability.RequestIdFilter;

/**
 * The single error mapper (OQ-22): RFC 9457 {@code ProblemDetail}, always with a machine-readable {@code code}.
 * Codes, groups, statuses and message texts all come from {@link ErrorCode}; this class only renders them.
 * 409 NOT_BOOKABLE also carries {@code reasons}, {@code suggestedStartTimes} (OQ-6, D4-5) and, for
 * VEHICLE_ALREADY_BOOKED, {@code conflictingAppointmentId}. Spring MVC's own
 * errors (validation, unreadable body, type mismatch, unknown route, 405...) keep Spring's problem details and get a
 * {@code code} added in {@link #handleExceptionInternal}. Every body also carries {@code requestId}, equal to the
 * {@code X-Request-Id} response header, so a client reporting an error can quote it (D5-1, OQ-24).
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

  @ExceptionHandler(BusinessException.class)
  ResponseEntity<ProblemDetail> handleBusiness(BusinessException e) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(e.code().status(), e.getMessage());
    problem.setProperty("code", e.code().name());
    if (!e.reasons().isEmpty()) {
      problem.setProperty("reasons", e.reasons().stream().map(Enum::name).toList());
    }
    if (e.conflictingAppointmentId() != null) {
      problem.setProperty("conflictingAppointmentId", e.conflictingAppointmentId());
    }
    if (e.suggestedStartTimes() != null) {
      problem.setProperty("suggestedStartTimes", e.suggestedStartTimes());
    }
    withRequestId(problem);
    return ResponseEntity.status(e.code().status()).body(problem);
  }

  /** D5-11: seconds a client should wait before retrying a 503 ({@code Retry-After}). */
  static final int RETRY_AFTER_SECONDS = 5;

  /**
   * Every other exception, classified by {@link ErrorCode#forUnexpected} (D5-11): a temporary infrastructure failure
   * (database unreachable, no transaction, query timeout) -> 503 SERVICE_UNAVAILABLE with {@code Retry-After},
   * logged at WARN; anything else -> 500 INTERNAL_ERROR, logged at ERROR. The exception's message is never returned.
   */
  @ExceptionHandler(Exception.class)
  ResponseEntity<ProblemDetail> handleUnexpected(Exception e) {
    ErrorCode code = ErrorCode.forUnexpected(e);
    if (code == ErrorCode.SERVICE_UNAVAILABLE) {
      log.warn(code.format(), e);
    } else {
      log.error(code.format(), e);
    }
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), code.format());
    problem.setProperty("code", code.name());
    withRequestId(problem);
    ResponseEntity.BodyBuilder response = ResponseEntity.status(code.status());
    if (code == ErrorCode.SERVICE_UNAVAILABLE) {
      response.header(HttpHeaders.RETRY_AFTER, String.valueOf(RETRY_AFTER_SECONDS));
    }
    return response.body(problem);
  }

  @Override
  protected ResponseEntity<Object> handleExceptionInternal(
      Exception ex, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, status, request);
    if (response != null && response.getBody() instanceof ProblemDetail problem) {
      ErrorCode code = status.value() == 404 ? ErrorCode.NOT_FOUND
          : status.is4xxClientError() ? ErrorCode.INVALID_REQUEST
          : ErrorCode.INTERNAL_ERROR;
      problem.setProperty("code", code.name());
      withRequestId(problem);
      if (ex instanceof MethodArgumentNotValidException invalid) {
        problem.setDetail(invalid.getBindingResult().getFieldErrors().stream()
            .map(f -> f.getField() + " " + f.getDefaultMessage())
            .sorted()
            .collect(Collectors.joining("; ")));
      } else if (ex instanceof HttpMessageNotReadableException unreadable) {
        problem.setDetail(ErrorCode.INVALID_REQUEST.format(safeReason(unreadable)));
      }
    }
    return response;
  }

  /** D5-1: the id set by {@link RequestIdFilter}; absent only outside an HTTP request (unit tests). */
  private static void withRequestId(ProblemDetail problem) {
    String requestId = RequestIdFilter.current();
    if (requestId != null) {
      problem.setProperty("requestId", requestId);
    }
  }

  /** A dotted lower-case package prefix such as {@code vuluu.com.x.} or {@code java.lang.} before a type name. */
  private static final Pattern PACKAGE_PREFIX = Pattern.compile("\\b(?:[a-z_][a-z0-9_]*\\.)+(?=[A-Z])");

  static final int MAX_REASON_LENGTH = 300;

  /**
   * The parser's reason, safe to return to a client. Covers bad JSON, wrong types, a startTime without offset (OQ-1)
   * and unknown fields such as endTime (OQ-4).
   *
   * <ul>
   *   <li>No nested cause (e.g. empty body): Spring's own message names the controller method signature, so a fixed
   *       text is returned instead.</li>
   *   <li>Otherwise the first line of the most specific cause, without "(class ...)" and with every package prefix
   *       removed ({@code vuluu.com...CreateAppointmentRequest} -> {@code CreateAppointmentRequest}), cut to 300
   *       characters.</li>
   * </ul>
   */
  static String safeReason(HttpMessageNotReadableException e) {
    Throwable cause = e.getMostSpecificCause();
    if (cause == e || cause.getMessage() == null) {
      return ErrorCode.REASON_MISSING_BODY;
    }
    String line = cause.getMessage().lines().findFirst().orElse("")
        .replaceAll("\\s*\\(class [^)]*\\)", "");
    line = PACKAGE_PREFIX.matcher(line).replaceAll("");
    return line.length() > MAX_REASON_LENGTH ? line.substring(0, MAX_REASON_LENGTH) : line;
  }
}
