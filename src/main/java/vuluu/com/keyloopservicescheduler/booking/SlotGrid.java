package vuluu.com.keyloopservicescheduler.booking;

import java.time.LocalDateTime;

/**
 * Start-time grid (OQ-5). A single code constant, deliberately not configuration: the database
 * CHECK service_type_duration_on_grid uses the same value, so changing it needs a migration.
 * Two sources of truth (a property and a constraint) could drift silently.
 */
public final class SlotGrid {

  public static final int MINUTES = 15;

  private SlotGrid() {
  }

  /** True when the dealership-local time is on the grid with zero seconds and nanos. */
  public static boolean isOnGrid(LocalDateTime localStart) {
    return localStart.getMinute() % MINUTES == 0
        && localStart.getSecond() == 0
        && localStart.getNano() == 0;
  }
}
