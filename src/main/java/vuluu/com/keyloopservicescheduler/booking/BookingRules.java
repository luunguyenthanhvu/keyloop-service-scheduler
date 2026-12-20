package vuluu.com.keyloopservicescheduler.booking;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import org.springframework.stereotype.Component;

/**
 * Pure booking rules, independent of the database so they can be unit tested with a fixed Clock.
 * Order of checks: grid (400), then booking window (422), then opening hours (422).
 */
@Component
public class BookingRules {

  private final Clock clock;

  public BookingRules(Clock clock) {
    this.clock = clock;
  }

  /**
   * Validates a requested start and returns the slot. The end is always computed here from the
   * service type's duration and never taken from the client (OQ-4).
   */
  public BookingSlot validateNewBooking(ZoneId zone, OffsetDateTime requestedStart, int durationMinutes) {
    Instant startAt = requestedStart.toInstant();
    Instant endAt = startAt.plus(Duration.ofMinutes(durationMinutes));
    LocalDateTime localStart = LocalDateTime.ofInstant(startAt, zone);
    LocalDateTime localEnd = LocalDateTime.ofInstant(endAt, zone);

    if (!SlotGrid.isOnGrid(localStart)) {
      throw new BookingException(
          ErrorCode.START_TIME_NOT_ON_GRID,
          "startTime must be on a " + SlotGrid.MINUTES
              + "-minute boundary in the dealership's local time, with zero seconds (was "
              + localStart + " " + zone + ")");
    }
    Instant now = clock.instant();
    if (startAt.isBefore(now)) {
      throw new BookingException(ErrorCode.START_TIME_IN_PAST, "startTime is in the past");
    }
    if (startAt.isAfter(now.plus(Duration.ofDays(BookingWindow.MAX_DAYS_AHEAD)))) {
      throw new BookingException(
          ErrorCode.START_TIME_BEYOND_HORIZON,
          "startTime is more than " + BookingWindow.MAX_DAYS_AHEAD + " days ahead");
    }
    if (!OpeningHours.contains(localStart, localEnd)) {
      throw new BookingException(
          ErrorCode.OUTSIDE_OPENING_HOURS,
          "The appointment (" + localStart + " to " + localEnd + " " + zone
              + ") must fit within opening hours " + OpeningHours.OPEN_DAYS + " "
              + OpeningHours.OPENS + "-" + OpeningHours.CLOSES);
    }
    return new BookingSlot(startAt, endAt, zone);
  }

  /** An appointment can be cancelled only before it starts (OQ-19). */
  public void checkCancellable(Instant appointmentStart) {
    if (!clock.instant().isBefore(appointmentStart)) {
      throw new BookingException(
          ErrorCode.APPOINTMENT_ALREADY_STARTED,
          "The appointment has already started and can no longer be cancelled");
    }
  }

  public Instant now() {
    return clock.instant();
  }
}
