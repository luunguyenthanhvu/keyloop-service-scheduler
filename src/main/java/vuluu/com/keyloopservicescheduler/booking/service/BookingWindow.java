package vuluu.com.keyloopservicescheduler.booking.service;

/** How far ahead a booking may start (OQ-21). "Now" comes from the injected Clock. */
public final class BookingWindow {

  public static final int MAX_DAYS_AHEAD = 90;

  private BookingWindow() {
  }
}
