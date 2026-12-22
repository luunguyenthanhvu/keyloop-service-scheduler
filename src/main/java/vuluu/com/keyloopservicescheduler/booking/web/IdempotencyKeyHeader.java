package vuluu.com.keyloopservicescheduler.booking.web;

import java.util.regex.Pattern;
import vuluu.com.keyloopservicescheduler.common.error.BusinessException;
import vuluu.com.keyloopservicescheduler.common.error.ErrorCode;

/**
 * The optional {@value #NAME} request header of {@code POST /api/v1/appointments} and the {@value #REPLAYED} response
 * header (OQ-18, T6.2, D6-4, D6-5).
 *
 * <p>Checked here, not with {@code @Pattern} on the parameter (D6-10): a constraint annotation on a handler parameter
 * switches Spring MVC to method validation, which would also change how the body's {@code @Valid} errors are reported
 * (a different exception and detail). The 400 is INVALID_REQUEST with the fixed reason
 * {@link ErrorCode#REASON_INVALID_IDEMPOTENCY_KEY}, so its detail starts with "Malformed request body" (the template
 * is unchanged on purpose). The format equals {@code X-Request-Id}'s and the database check
 * {@code idempotency_key_format} (V3). Like Spring MVC's own 400s, this one never reaches {@code BookingService.book}
 * and is not counted in {@code booking.outcome} (D5-4).
 */
public final class IdempotencyKeyHeader {

  public static final String NAME = "Idempotency-Key";
  public static final String REPLAYED = "Idempotent-Replayed";
  public static final String FORMAT = "[A-Za-z0-9-]{1,64}";

  private static final Pattern PATTERN = Pattern.compile(FORMAT);

  private IdempotencyKeyHeader() {
  }

  /** The key, or null when the header is absent; a present but malformed key -> 400 INVALID_REQUEST (not echoed). */
  static String checked(String header) {
    if (header != null && !PATTERN.matcher(header).matches()) {
      throw new BusinessException(ErrorCode.INVALID_REQUEST, ErrorCode.REASON_INVALID_IDEMPOTENCY_KEY);
    }
    return header;
  }
}
