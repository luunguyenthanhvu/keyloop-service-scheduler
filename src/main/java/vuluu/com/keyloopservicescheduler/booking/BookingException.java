package vuluu.com.keyloopservicescheduler.booking;

import java.util.List;

/** A request the API refuses with a well-defined status and code. Mapped to RFC 9457 ProblemDetail. */
public class BookingException extends RuntimeException {

  private final ErrorCode code;
  private final List<ReasonCode> reasons;
  private final Long conflictingAppointmentId;

  public BookingException(ErrorCode code, String message) {
    this(code, message, List.of(), null);
  }

  public BookingException(
      ErrorCode code, String message, List<ReasonCode> reasons, Long conflictingAppointmentId) {
    super(message);
    this.code = code;
    this.reasons = List.copyOf(reasons);
    this.conflictingAppointmentId = conflictingAppointmentId;
  }

  public static BookingException notFound(String what, long id) {
    return new BookingException(ErrorCode.NOT_FOUND, what + " " + id + " does not exist");
  }

  public static BookingException notBookable(List<ReasonCode> reasons, Long conflictingAppointmentId) {
    return new BookingException(
        ErrorCode.NOT_BOOKABLE,
        "The requested slot cannot be booked: " + reasons,
        reasons,
        conflictingAppointmentId);
  }

  public ErrorCode code() {
    return code;
  }

  public List<ReasonCode> reasons() {
    return reasons;
  }

  public Long conflictingAppointmentId() {
    return conflictingAppointmentId;
  }
}
