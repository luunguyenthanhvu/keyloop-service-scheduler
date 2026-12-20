package vuluu.com.keyloopservicescheduler.booking;

/** How far ahead a booking may start (OQ-21). A code constant; "now" comes from the injected Clock. */
public final class BookingWindow {

  public static final int MAX_DAYS_AHEAD = 90;

  private BookingWindow() {
  }
}
