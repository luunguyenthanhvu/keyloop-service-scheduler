package vuluu.com.keyloopservicescheduler.common.error;

import java.util.List;

/**
 * A request refused for a known reason. The message always comes from {@link ErrorCode#format}: there is no
 * constructor that takes free text. Rendered as RFC 9457 ProblemDetail by {@link ApiExceptionHandler}.
 */
public class BusinessException extends RuntimeException {

  private final ErrorCode code;
  private final List<ErrorCode> reasons;
  private final Long conflictingAppointmentId;

  /** A refusal with the code's message; {@code args} fill its template. */
  public BusinessException(ErrorCode code, Object... args) {
    this(code, List.of(), null, args);
  }

  private BusinessException(ErrorCode code, List<ErrorCode> reasons, Long conflictingAppointmentId,
      Object... args) {
    super(code.format(args));
    if (code.isReason()) {
      throw new IllegalArgumentException(code + " is a 409 reason, not a top-level code");
    }
    this.code = code;
    this.reasons = List.copyOf(reasons);
    this.conflictingAppointmentId = conflictingAppointmentId;
  }

  public static BusinessException notFound(Resource resource, long id) {
    return new BusinessException(ErrorCode.NOT_FOUND, resource, id);
  }

  /**
   * 409 with every applicable reason (OQ-6); {@code conflictingAppointmentId} only for VEHICLE_ALREADY_BOOKED (OQ-20).
   */
  public static BusinessException notBookable(List<ErrorCode> reasons, Long conflictingAppointmentId) {
    if (reasons.isEmpty() || !reasons.stream().allMatch(ErrorCode::isReason)) {
      throw new IllegalArgumentException("NOT_BOOKABLE needs at least one reason, all CONFLICT_REASON: " + reasons);
    }
    return new BusinessException(ErrorCode.NOT_BOOKABLE, reasons, conflictingAppointmentId, reasons);
  }

  public ErrorCode code() {
    return code;
  }

  public List<ErrorCode> reasons() {
    return reasons;
  }

  public Long conflictingAppointmentId() {
    return conflictingAppointmentId;
  }
}
