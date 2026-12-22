package vuluu.com.keyloopservicescheduler.booking.web.dto;

import java.time.Instant;
import java.time.LocalDateTime;

/**
 * A booked appointment (REQ-3.4): ids of the assigned technician and bay, times in UTC and in dealership-local time
 * (OQ-1). {@code endTime} is the server-computed snapshot (OQ-4). {@code cancelledAt} is null while CONFIRMED and
 * set when CANCELLED (OQ-19, D4-2).
 */
public record AppointmentResponse(
    long id,
    String status,
    Instant startTime,
    Instant endTime,
    LocalDateTime localStartTime,
    LocalDateTime localEndTime,
    String timeZone,
    Ref dealership,
    ServiceTypeRef serviceType,
    VehicleRef vehicle,
    Ref customer,
    Ref technician,
    Ref serviceBay,
    Instant createdAt,
    Instant cancelledAt) {

  public record Ref(long id, String name) {
  }

  public record ServiceTypeRef(long id, String code, String name) {
  }

  public record VehicleRef(long id, String vin, String make, String model) {
  }
}
