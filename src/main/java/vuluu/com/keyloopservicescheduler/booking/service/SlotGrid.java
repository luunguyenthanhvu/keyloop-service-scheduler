package vuluu.com.keyloopservicescheduler.booking.service;

import java.time.LocalDateTime;

/**
 * Start-time grid (OQ-5). A code constant, not configuration: the CHECKs in V1 ({@code appointment_start_on_grid},
 * {@code *_duration_valid}, {@code opening_hours_on_grid}) use the same 15, so changing it needs a migration.
 */
public final class SlotGrid {

  public static final int MINUTES = 15;

  private SlotGrid() {
  }

  /** On the grid in dealership-local time, with zero seconds and nanos. */
  public static boolean isOnGrid(LocalDateTime local) {
    return local.getMinute() % MINUTES == 0 && local.getSecond() == 0 && local.getNano() == 0;
  }
}
