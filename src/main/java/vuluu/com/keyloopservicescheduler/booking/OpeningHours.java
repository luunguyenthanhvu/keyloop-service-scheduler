package vuluu.com.keyloopservicescheduler.booking;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.Set;

/**
 * One shared opening window for every dealership, applied in each dealership's own time zone
 * (OQ-3). Technicians are available whenever the workshop is open (OQ-11). An appointment must
 * start and end inside one day's window. No lunch breaks, holidays or shifts (documented
 * assumptions).
 */
public final class OpeningHours {

  public static final Set<DayOfWeek> OPEN_DAYS = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
  public static final LocalTime OPENS = LocalTime.of(8, 0);
  public static final LocalTime CLOSES = LocalTime.of(18, 0);

  private OpeningHours() {
  }

  /** [localStart, localEnd) must lie on one open day, within [OPENS, CLOSES]. */
  public static boolean contains(LocalDateTime localStart, LocalDateTime localEnd) {
    return OPEN_DAYS.contains(localStart.getDayOfWeek())
        && localStart.toLocalDate().equals(localEnd.toLocalDate())
        && !localStart.toLocalTime().isBefore(OPENS)
        && !localEnd.toLocalTime().isAfter(CLOSES);
  }
}
