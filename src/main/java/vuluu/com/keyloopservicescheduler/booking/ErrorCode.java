package vuluu.com.keyloopservicescheduler.booking;

import org.springframework.http.HttpStatus;

/** Machine-readable error codes returned in ProblemDetail.code (OQ-22). */
public enum ErrorCode {
  INVALID_REQUEST(HttpStatus.BAD_REQUEST),
  START_TIME_NOT_ON_GRID(HttpStatus.BAD_REQUEST),
  START_TIME_IN_PAST(HttpStatus.UNPROCESSABLE_CONTENT),
  START_TIME_BEYOND_HORIZON(HttpStatus.UNPROCESSABLE_CONTENT),
  OUTSIDE_OPENING_HOURS(HttpStatus.UNPROCESSABLE_CONTENT),
  APPOINTMENT_ALREADY_STARTED(HttpStatus.UNPROCESSABLE_CONTENT),
  NOT_FOUND(HttpStatus.NOT_FOUND),
  NOT_BOOKABLE(HttpStatus.CONFLICT),
  APPOINTMENT_ALREADY_CANCELLED(HttpStatus.CONFLICT);

  private final HttpStatus status;

  ErrorCode(HttpStatus status) {
    this.status = status;
  }

  public HttpStatus status() {
    return status;
  }
}
