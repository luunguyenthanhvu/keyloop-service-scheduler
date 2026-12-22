package vuluu.com.keyloopservicescheduler.common.error;

import java.util.List;
import vuluu.com.keyloopservicescheduler.common.web.dto.StartTimeResponse;

/**
 * A request refused for a known reason. The message always comes from {@link ErrorCode#format}: there is no
 * constructor that takes free text. Rendered as RFC 9457 ProblemDetail by {@link ApiExceptionHandler}.
 */
public class BusinessException extends RuntimeException {

  private final ErrorCode code;
  private final List<ErrorCode> reasons;
  private final Long conflictingAppointmentId;
  /** Null: no {@code suggestedStartTimes} property. Empty: the property is {@code []} (OQ-6, D4-5). */
  private final List<StartTimeResponse> suggestedStartTimes;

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
    this.suggestedStartTimes = null;
  }

  private BusinessException(BusinessException original, List<StartTimeResponse> suggestedStartTimes) {
    super(original.getMessage());
    this.code = original.code;
    this.reasons = original.reasons;
    this.conflictingAppointmentId = original.conflictingAppointmentId;
    this.suggestedStartTimes = List.copyOf(suggestedStartTimes);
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

  /**
   * The same refusal with {@code suggestedStartTimes} (OQ-6, T4.4, D4-5); only for NOT_BOOKABLE. Typed with the shared
   * {@link StartTimeResponse} DTO (common/web/dto), so this package does not depend on a feature.
   */
  public BusinessException withSuggestedStartTimes(List<StartTimeResponse> suggestions) {
    if (code != ErrorCode.NOT_BOOKABLE) {
      throw new IllegalArgumentException("suggestedStartTimes belong only to NOT_BOOKABLE, not " + code);
    }
    return new BusinessException(this, suggestions);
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

  /** Null when the response has no {@code suggestedStartTimes} property. */
  public List<StartTimeResponse> suggestedStartTimes() {
    return suggestedStartTimes;
  }
}
