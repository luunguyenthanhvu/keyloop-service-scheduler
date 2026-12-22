package vuluu.com.keyloopservicescheduler.booking.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import vuluu.com.keyloopservicescheduler.booking.web.dto.CreateAppointmentRequest;

/**
 * The request hash stored with an Idempotency-Key (OQ-18, T6.2, D6-4): SHA-256, lower-case hex, of the canonical
 * request after deserialisation, never of the raw bytes, so whitespace, key order and the offset notation do not
 * matter.
 *
 * <p>Canonical form: {@code vehicleId|serviceTypeId|dealershipId|startTime as a UTC instant}, for example
 * {@code 1|1|1|2027-01-05T09:00:00Z}. {@code 2027-01-05T10:00+01:00} and {@code 2027-01-05T09:00Z} are the same
 * instant, so the same request. Changing this form changes every stored hash: replays of older keys would then get
 * 422, so it is pinned by a test.
 */
public final class RequestHash {

  private RequestHash() {
  }

  public static String canonical(CreateAppointmentRequest request) {
    return request.vehicleId() + "|" + request.serviceTypeId() + "|" + request.dealershipId() + "|"
        + request.startTime().toInstant();
  }

  public static String of(CreateAppointmentRequest request) {
    try {
      byte[] digest = MessageDigest.getInstance("SHA-256")
          .digest(canonical(request).getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException e) {
      // Every Java platform must provide SHA-256 (java.security.MessageDigest javadoc).
      throw new IllegalStateException(e);
    }
  }
}
