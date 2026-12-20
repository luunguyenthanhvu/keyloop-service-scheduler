package vuluu.com.keyloopservicescheduler.api;

import java.net.URI;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import vuluu.com.keyloopservicescheduler.booking.BookingException;
import vuluu.com.keyloopservicescheduler.booking.ErrorCode;

/**
 * Maps errors to RFC 9457 problem details (OQ-22). Every problem we produce has a machine-readable
 * 'code'; 409 NOT_BOOKABLE also has 'reasons' and, for VEHICLE_ALREADY_BOOKED,
 * 'conflictingAppointmentId'. Spring MVC's own errors (404 no route, 405, 415...) keep Spring's
 * standard problem details via {@link ResponseEntityExceptionHandler}.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);
  private static final String TYPE_BASE = "https://keyloop-scheduler.example/problems/";

  @ExceptionHandler(BookingException.class)
  public ResponseEntity<ProblemDetail> handleBooking(BookingException e) {
    ProblemDetail problem = problem(e.code(), e.getMessage());
    if (!e.reasons().isEmpty()) {
      problem.setProperty("reasons", e.reasons());
    }
    if (e.conflictingAppointmentId() != null) {
      problem.setProperty("conflictingAppointmentId", e.conflictingAppointmentId());
    }
    return ResponseEntity.status(e.code().status()).body(problem);
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ProblemDetail> handleUnexpected(Exception e) {
    log.error("Unexpected error", e);
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
        "Unexpected error. Quote the X-Request-Id response header when reporting it.");
    problem.setProperty("code", "INTERNAL_ERROR");
    return ResponseEntity.internalServerError().body(problem);
  }

  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    String detail = ex.getBindingResult().getFieldErrors().stream()
        .map(f -> f.getField() + " " + f.getDefaultMessage())
        .sorted()
        .collect(Collectors.joining("; "));
    return badRequest(detail);
  }

  /** Malformed JSON, wrong types, a start time without offset, or an unknown field such as endTime. */
  @Override
  protected ResponseEntity<Object> handleHttpMessageNotReadable(
      HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    // Strip "(class com.example...)" so internal class names do not leak to clients.
    String reason = firstLine(ex.getMostSpecificCause().getMessage()).replaceAll("\\s*\\(class [^)]*\\)", "");
    return badRequest("Malformed request body: " + reason);
  }

  @Override
  protected ResponseEntity<Object> handleMissingServletRequestParameter(
      MissingServletRequestParameterException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    return badRequest(ex.getMessage());
  }

  @Override
  protected ResponseEntity<Object> handleTypeMismatch(
      TypeMismatchException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    return badRequest("Invalid value for '" + ex.getPropertyName() + "': " + ex.getValue());
  }

  private static ResponseEntity<Object> badRequest(String detail) {
    return ResponseEntity.badRequest().body(problem(ErrorCode.INVALID_REQUEST, detail));
  }

  private static ProblemDetail problem(ErrorCode code, String detail) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
    problem.setType(URI.create(TYPE_BASE + code.name().toLowerCase().replace('_', '-')));
    problem.setTitle(code.name());
    problem.setProperty("code", code.name());
    return problem;
  }

  private static String firstLine(String message) {
    if (message == null) {
      return "unreadable";
    }
    int newline = message.indexOf('\n');
    String line = newline < 0 ? message : message.substring(0, newline);
    return line.length() > 300 ? line.substring(0, 300) : line;
  }
}
