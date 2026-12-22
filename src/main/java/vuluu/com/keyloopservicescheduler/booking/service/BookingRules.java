package vuluu.com.keyloopservicescheduler.booking.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import org.springframework.stereotype.Component;
import vuluu.com.keyloopservicescheduler.common.error.BusinessException;
import vuluu.com.keyloopservicescheduler.common.error.ErrorCode;

/**
 * Pure booking rules: no database, "now" from the injected Clock, so every rule is unit tested (T2.1).
 * Order of {@link #validate}: grid (400), booking window (422), opening hours (422).
 */
@Component
public class BookingRules {

  private final Clock clock;

  public BookingRules(Clock clock) {
    this.clock = clock;
  }

  /** BR-4 (OQ-4): the dealership's override if there is one, else the service type's default. */
  public static int durationMinutes(int defaultMinutes, Integer overrideMinutes) {
    return overrideMinutes != null ? overrideMinutes : defaultMinutes;
  }

  /** The end is always computed by the server from the duration, never taken from the client (OQ-4). */
  public static TimeSlot slot(OffsetDateTime requestedStart, ZoneId zone, int durationMinutes) {
    Instant startAt = requestedStart.toInstant();
    return new TimeSlot(startAt, startAt.plus(Duration.ofMinutes(durationMinutes)), zone);
  }

  public void validate(TimeSlot slot, List<OpeningInterval> openingHours) {
    checkOnGrid(slot);
    checkBookingWindow(slot);
    checkOpeningHours(slot, openingHours);
  }

  /** BR-3 (OQ-5): start on the 15-minute grid in dealership-local time -> else 400. */
  void checkOnGrid(TimeSlot slot) {
    LocalDateTime local = slot.localStart();
    if (!SlotGrid.isOnGrid(local)) {
      throw new BusinessException(ErrorCode.START_TIME_NOT_ON_GRID, SlotGrid.MINUTES, local, slot.zone());
    }
  }

  /**
   * BR-5 (OQ-21): start strictly after now (assumption G1: a start equal to now is in the past) and at most
   * {@link BookingWindow#MAX_DAYS_AHEAD} days after now (assumption G2: now + 90 days itself is allowed) -> else 422.
   */
  void checkBookingWindow(TimeSlot slot) {
    if (!isInFuture(slot.startAt())) {
      throw new BusinessException(ErrorCode.START_TIME_IN_PAST);
    }
    if (!isWithinHorizon(slot.startAt())) {
      throw new BusinessException(ErrorCode.START_TIME_BEYOND_HORIZON, BookingWindow.MAX_DAYS_AHEAD);
    }
  }

  /**
   * BR-5 as a predicate, for the slot engine (D4-3): the same two checks {@link #checkBookingWindow} throws on, so the
   * listing and the booking can never disagree about the window.
   */
  public boolean isWithinWindow(Instant start) {
    return isInFuture(start) && isWithinHorizon(start);
  }

  /** G1: a start equal to now is in the past. */
  private boolean isInFuture(Instant start) {
    return start.isAfter(clock.instant());
  }

  /** G2: now + 90 days itself is allowed. */
  private boolean isWithinHorizon(Instant start) {
    return !start.isAfter(clock.instant().plus(Duration.ofDays(BookingWindow.MAX_DAYS_AHEAD)));
  }

  /** The last instant a booking may start (now + {@link BookingWindow#MAX_DAYS_AHEAD} days, G2). */
  public Instant horizon() {
    return clock.instant().plus(Duration.ofDays(BookingWindow.MAX_DAYS_AHEAD));
  }

  /**
   * BR-6 (OQ-3): {@code [localStart, localEnd)} fits inside ONE opening interval of that weekday, evaluated in local
   * time, so a lunch break splits the day and DST is handled by the zone rules -> else 422.
   */
  void checkOpeningHours(TimeSlot slot, List<OpeningInterval> openingHours) {
    if (!fitsOneInterval(slot, openingHours)) {
      throw new BusinessException(ErrorCode.OUTSIDE_OPENING_HOURS, slot.localStart(), slot.localEnd(), slot.zone());
    }
  }

  /** BR-6 as a predicate, shared by {@link #checkOpeningHours} and the slot engine (D4-3). */
  public static boolean fitsOneInterval(TimeSlot slot, List<OpeningInterval> openingHours) {
    LocalDateTime start = slot.localStart();
    LocalDateTime end = slot.localEnd();
    return start.toLocalDate().equals(end.toLocalDate()) && openingHours.stream().anyMatch(i ->
        i.day() == start.getDayOfWeek()
            && !start.toLocalTime().isBefore(i.opens())
            && !end.toLocalTime().isAfter(i.closes()));
  }

  public Instant now() {
    return clock.instant();
  }
}
