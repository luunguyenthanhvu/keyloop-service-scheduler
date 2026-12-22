package vuluu.com.keyloopservicescheduler.catalog.web.dto;

import java.time.LocalTime;
import java.util.List;

/**
 * A dealership as reference data (T5.6): its IANA time zone (OQ-1), weekly opening intervals in local time (OQ-3; a
 * day with no interval is closed) and per-dealership duration overrides (OQ-4; service types not listed use their
 * default duration).
 */
public record DealershipResponse(
    long id,
    String name,
    String timeZone,
    List<OpeningInterval> openingHours,
    List<ServiceDuration> serviceDurations) {

  /** One opening interval, {@code [opens, closes)} in the dealership's local time; {@code dayOfWeek} like MONDAY. */
  public record OpeningInterval(String dayOfWeek, LocalTime opens, LocalTime closes) {
  }

  /** A duration override for one service type at this dealership (OQ-4). */
  public record ServiceDuration(long serviceTypeId, int durationMinutes) {
  }
}
