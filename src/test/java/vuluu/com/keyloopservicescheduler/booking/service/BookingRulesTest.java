package vuluu.com.keyloopservicescheduler.booking.service;

import static java.time.DayOfWeek.MONDAY;
import static java.time.DayOfWeek.SATURDAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import vuluu.com.keyloopservicescheduler.common.error.BusinessException;
import vuluu.com.keyloopservicescheduler.common.error.ErrorCode;

/** Pure rules with a fixed clock (T2.1, T2.2). Now = Monday 2027-01-04 00:00 UTC. */
class BookingRulesTest {

  static final Instant NOW = Instant.parse("2027-01-04T00:00:00Z");
  static final ZoneId LONDON = ZoneId.of("Europe/London");
  static final ZoneId HO_CHI_MINH = ZoneId.of("Asia/Ho_Chi_Minh");

  /** London: Mon-Fri 08:00-17:00. */
  static final List<OpeningInterval> LONDON_HOURS = weekly(EnumSet.range(MONDAY, DayOfWeek.FRIDAY), "08:00", "17:00");
  /** Ho Chi Minh: Mon-Sat 08:00-12:00 and 13:00-17:30 (lunch break). */
  static final List<OpeningInterval> HCM_HOURS = concat(
      weekly(EnumSet.range(MONDAY, SATURDAY), "08:00", "12:00"),
      weekly(EnumSet.range(MONDAY, SATURDAY), "13:00", "17:30"));

  final BookingRules rules = new BookingRules(Clock.fixed(NOW, ZoneOffset.UTC));

  @Nested
  @DisplayName("BR-4 duration and end (OQ-4)")
  class Duration {

    @Test
    @DisplayName("BR-4/OQ-4: dealership override wins over the default")
    void overrideWins() {
      assertThat(BookingRules.durationMinutes(120, 150)).isEqualTo(150);
    }

    @Test
    @DisplayName("BR-4/OQ-4: no override -> service type default")
    void defaultWithoutOverride() {
      assertThat(BookingRules.durationMinutes(120, null)).isEqualTo(120);
    }

    @Test
    @DisplayName("BR-4/OQ-4: end = start + duration, computed by the server; the request offset does not matter")
    void endComputed() {
      TimeSlot slot = BookingRules.slot(OffsetDateTime.parse("2027-01-05T16:00:00+07:00"), HO_CHI_MINH, 150);
      assertThat(slot.startAt()).isEqualTo(Instant.parse("2027-01-05T09:00:00Z"));
      assertThat(slot.endAt()).isEqualTo(Instant.parse("2027-01-05T11:30:00Z"));
    }
  }

  @Nested
  @DisplayName("BR-3 15-minute grid in local time (OQ-5) -> 400")
  class Grid {

    @Test
    @DisplayName("BR-3/OQ-5: 09:00 and 09:45 local are on the grid")
    void onGrid() {
      assertThatCode(() -> rules.checkOnGrid(slot("2027-01-05T09:00:00Z", LONDON, 60))).doesNotThrowAnyException();
      assertThatCode(() -> rules.checkOnGrid(slot("2027-01-05T09:45:00Z", LONDON, 60))).doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"2027-01-05T09:10:00Z", "2027-01-05T09:00:30Z", "2027-01-05T09:00:00.001Z"})
    @DisplayName("BR-3/OQ-5: off-grid minutes, seconds or millis -> START_TIME_NOT_ON_GRID")
    void offGrid(String start) {
      assertCode(() -> rules.checkOnGrid(slot(start, LONDON, 60)), ErrorCode.START_TIME_NOT_ON_GRID);
    }

    @Test
    @DisplayName("BR-3/OQ-5: grid is checked in local time; a +05:45 zone (Kathmandu) still has 09:00 local on grid")
    void localGridInQuarterHourZone() {
      // 09:00 in Asia/Kathmandu (+05:45) = 03:15 UTC.
      assertThatCode(() -> rules.checkOnGrid(slot("2027-01-05T03:15:00Z", ZoneId.of("Asia/Kathmandu"), 60)))
          .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("BR-3/OQ-5: +05:30 zone (Kolkata) - 09:00 UTC is 14:30 local, on grid; 09:10 UTC is 14:40, off grid")
    void halfHourZone() {
      ZoneId kolkata = ZoneId.of("Asia/Kolkata");
      assertThatCode(() -> rules.checkOnGrid(slot("2027-01-05T09:00:00Z", kolkata, 60))).doesNotThrowAnyException();
      assertCode(() -> rules.checkOnGrid(slot("2027-01-05T09:10:00Z", kolkata, 60)), ErrorCode.START_TIME_NOT_ON_GRID);
    }

    @Test
    @DisplayName("BR-3/OQ-5: the 400 message names the local time and zone")
    void messageNamesLocalTime() {
      assertThatThrownBy(() -> rules.checkOnGrid(slot("2027-01-05T09:10:00Z", LONDON, 60)))
          .hasMessageContaining("2027-01-05T09:10").hasMessageContaining("Europe/London");
    }

    @Test
    @DisplayName("BR-3 before BR-5: an off-grid start in the past is 400, not 422 (validate order)")
    void gridCheckedFirst() {
      assertCode(() -> rules.validate(slot("2027-01-03T09:10:00Z", LONDON, 60), LONDON_HOURS),
          ErrorCode.START_TIME_NOT_ON_GRID);
    }
  }

  @Nested
  @DisplayName("BR-5 booking window (OQ-21, G1, G2) -> 422")
  class Window {

    @Test
    @DisplayName("BR-5/OQ-21: start before now -> START_TIME_IN_PAST")
    void past() {
      assertCode(() -> rules.checkBookingWindow(slot("2027-01-03T09:00:00Z", LONDON, 60)),
          ErrorCode.START_TIME_IN_PAST);
    }

    @Test
    @DisplayName("BR-5/G1: start equal to now -> START_TIME_IN_PAST")
    void equalToNowIsPast() {
      assertCode(() -> rules.checkBookingWindow(slot("2027-01-04T00:00:00Z", LONDON, 60)),
          ErrorCode.START_TIME_IN_PAST);
    }

    @Test
    @DisplayName("BR-5/G2: start exactly now + 90 days is allowed")
    void exactlyNinetyDaysAllowed() {
      assertThatCode(() -> rules.checkBookingWindow(slot("2027-04-04T00:00:00Z", LONDON, 60)))
          .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("BR-5/G1: the first grid slot after now (now + 15 min) is allowed")
    void justAfterNowAllowed() {
      assertThatCode(() -> rules.checkBookingWindow(slot("2027-01-04T00:15:00Z", LONDON, 60)))
          .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("BR-5/OQ-21: one second before now -> START_TIME_IN_PAST")
    void oneSecondBeforeNow() {
      assertCode(() -> rules.checkBookingWindow(slot("2027-01-03T23:59:59Z", LONDON, 60)),
          ErrorCode.START_TIME_IN_PAST);
    }

    @Test
    @DisplayName("BR-5/G2: start 15 minutes after now + 90 days -> START_TIME_BEYOND_HORIZON")
    void beyondHorizon() {
      assertCode(() -> rules.checkBookingWindow(slot("2027-04-04T00:15:00Z", LONDON, 60)),
          ErrorCode.START_TIME_BEYOND_HORIZON);
    }
  }

  @Nested
  @DisplayName("BR-6 inside one opening interval (OQ-3) -> 422")
  class OpeningHours {

    @Test
    @DisplayName("BR-6/OQ-3: inside the interval; ending exactly at closing time is allowed")
    void inside() {
      assertThatCode(() -> rules.checkOpeningHours(slot("2027-01-05T08:00:00Z", LONDON, 60), LONDON_HOURS))
          .doesNotThrowAnyException();
      assertThatCode(() -> rules.checkOpeningHours(slot("2027-01-05T16:00:00Z", LONDON, 60), LONDON_HOURS))
          .doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "2027-01-05T07:45:00Z", // starts before opening
        "2027-01-05T16:15:00Z", // ends 17:15, after closing
        "2027-01-09T09:00:00Z", // Saturday: no interval
        "2027-01-10T09:00:00Z"  // Sunday
    })
    @DisplayName("BR-6/OQ-3: before opening, after closing or on a closed day -> OUTSIDE_OPENING_HOURS")
    void outside(String start) {
      assertCode(() -> rules.checkOpeningHours(slot(start, LONDON, 60), LONDON_HOURS), ErrorCode.OUTSIDE_OPENING_HOURS);
    }

    @Test
    @DisplayName("BR-6/OQ-3: lunch break - 11:30-12:30 local spans two intervals -> OUTSIDE_OPENING_HOURS")
    void spanningLunchBreakRefused() {
      // 11:30 in Ho Chi Minh (+07:00) = 04:30 UTC.
      assertCode(() -> rules.checkOpeningHours(slot("2027-01-05T04:30:00Z", HO_CHI_MINH, 60), HCM_HOURS),
          ErrorCode.OUTSIDE_OPENING_HOURS);
    }

    @Test
    @DisplayName("BR-6/OQ-3: lunch break - 11:00-12:00 and 13:00-14:00 local each fit one interval")
    void eitherSideOfLunchAccepted() {
      assertThatCode(() -> rules.checkOpeningHours(slot("2027-01-05T04:00:00Z", HO_CHI_MINH, 60), HCM_HOURS))
          .doesNotThrowAnyException();
      assertThatCode(() -> rules.checkOpeningHours(slot("2027-01-05T06:00:00Z", HO_CHI_MINH, 60), HCM_HOURS))
          .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("BR-6/OQ-1: DST - in British Summer Time 07:00 UTC is 08:00 local, so it is inside opening hours")
    void summerTimeUsesLocalClock() {
      assertThatCode(() -> rules.checkOpeningHours(slot("2027-06-08T07:00:00Z", LONDON, 60), LONDON_HOURS))
          .doesNotThrowAnyException();
      // In winter the same UTC time is 07:00 local: before opening.
      assertCode(() -> rules.checkOpeningHours(slot("2027-01-05T07:00:00Z", LONDON, 60), LONDON_HOURS),
          ErrorCode.OUTSIDE_OPENING_HOURS);
    }

    @Test
    @DisplayName("BR-6/OQ-1: DST - in summer 16:00 UTC is 17:00 local, so a 60-minute job ends after closing")
    void summerTimeClosing() {
      assertCode(() -> rules.checkOpeningHours(slot("2027-06-08T16:00:00Z", LONDON, 60), LONDON_HOURS),
          ErrorCode.OUTSIDE_OPENING_HOURS);
    }

    @Test
    @DisplayName("BR-6/OQ-2: a start exactly at closing time is refused ([opens, closes) is the open window)")
    void startAtClosingRefused() {
      assertCode(() -> rules.checkOpeningHours(slot("2027-01-05T17:00:00Z", LONDON, 15), LONDON_HOURS),
          ErrorCode.OUTSIDE_OPENING_HOURS);
    }

    @Test
    @DisplayName("BR-6/OQ-3: a job that fills the whole interval (08:00-17:00, 540 min) is accepted")
    void fillsWholeInterval() {
      assertThatCode(() -> rules.checkOpeningHours(slot("2027-01-05T08:00:00Z", LONDON, 540), LONDON_HOURS))
          .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("BR-6/OQ-3: a job longer than the interval (555 min) is refused")
    void longerThanInterval() {
      assertCode(() -> rules.checkOpeningHours(slot("2027-01-05T08:00:00Z", LONDON, 555), LONDON_HOURS),
          ErrorCode.OUTSIDE_OPENING_HOURS);
    }

    @Test
    @DisplayName("BR-6/OQ-3: no opening hours at all -> closed every day")
    void noOpeningHours() {
      assertCode(() -> rules.checkOpeningHours(slot("2027-01-05T09:00:00Z", LONDON, 60), List.of()),
          ErrorCode.OUTSIDE_OPENING_HOURS);
    }

    @Test
    @DisplayName("BR-6/OQ-3: the matching interval must be on the same weekday (Monday hours do not open Tuesday)")
    void otherWeekdayDoesNotCount() {
      List<OpeningInterval> mondayOnly = weekly(EnumSet.of(MONDAY), "08:00", "17:00");
      assertCode(() -> rules.checkOpeningHours(slot("2027-01-05T09:00:00Z", LONDON, 60), mondayOnly),
          ErrorCode.OUTSIDE_OPENING_HOURS);
    }

    @Test
    @DisplayName("BR-6/OQ-3: the weekday is the LOCAL weekday (Mon 23:00 UTC is Tue 06:00 in Ho Chi Minh)")
    void localWeekday() {
      List<OpeningInterval> tuesdayEarly = weekly(EnumSet.of(DayOfWeek.TUESDAY), "06:00", "08:00");
      assertThatCode(() -> rules.checkOpeningHours(slot("2027-01-04T23:00:00Z", HO_CHI_MINH, 60), tuesdayEarly))
          .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("BR-6/OQ-3: a job running past local midnight is refused even if the end clock time looks early")
    void pastMidnightRefused() {
      // Late interval 22:00-23:45; 23:00 + 90 min ends 00:30 the next day: 00:30 is "before" 23:45 on the clock.
      List<OpeningInterval> late = weekly(EnumSet.of(DayOfWeek.TUESDAY), "22:00", "23:45");
      assertCode(() -> rules.checkOpeningHours(slot("2027-01-05T23:00:00Z", LONDON, 90), late),
          ErrorCode.OUTSIDE_OPENING_HOURS);
    }
  }

  @Nested
  @DisplayName("validate(): order and happy path")
  class Validate {

    @Test
    @DisplayName("BR-5 before BR-6: a past start on a closed day is START_TIME_IN_PAST, not OUTSIDE_OPENING_HOURS")
    void windowBeforeOpeningHours() {
      assertCode(() -> rules.validate(slot("2027-01-02T09:00:00Z", LONDON, 60), LONDON_HOURS),
          ErrorCode.START_TIME_IN_PAST);
    }

    @Test
    @DisplayName("BR-5 before BR-6: beyond the horizon on a closed day is START_TIME_BEYOND_HORIZON")
    void horizonBeforeOpeningHours() {
      assertCode(() -> rules.validate(slot("2027-06-05T09:00:00Z", LONDON, 60), LONDON_HOURS),
          ErrorCode.START_TIME_BEYOND_HORIZON);
    }

    @Test
    @DisplayName("REQ-2.1: a valid slot passes every rule")
    void validSlot() {
      assertThatCode(() -> rules.validate(slot("2027-01-05T09:00:00Z", LONDON, 60), LONDON_HOURS))
          .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("OQ-21: now() comes from the injected Clock, never the system clock")
    void nowFromClock() {
      assertThat(rules.now()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("OQ-1: a request with a negative offset is converted to the right instant")
    void negativeOffset() {
      TimeSlot slot = BookingRules.slot(OffsetDateTime.parse("2027-01-05T04:00:00-05:00"), LONDON, 60);
      assertThat(slot.startAt()).isEqualTo(Instant.parse("2027-01-05T09:00:00Z"));
      assertThat(slot.localStart().toLocalTime()).isEqualTo(LocalTime.of(9, 0));
    }
  }

  // ---------------------------------------------------------------------------------------------

  static TimeSlot slot(String startUtc, ZoneId zone, int minutes) {
    return BookingRules.slot(OffsetDateTime.parse(startUtc), zone, minutes);
  }

  static void assertCode(ThrowingCallable call, ErrorCode expected) {
    assertThatThrownBy(call)
        .isInstanceOf(BusinessException.class)
        .extracting(e -> ((BusinessException) e).code())
        .isEqualTo(expected);
  }

  static List<OpeningInterval> weekly(EnumSet<DayOfWeek> days, String opens, String closes) {
    return days.stream().map(d -> new OpeningInterval(d, LocalTime.parse(opens), LocalTime.parse(closes))).toList();
  }

  static List<OpeningInterval> concat(List<OpeningInterval> a, List<OpeningInterval> b) {
    List<OpeningInterval> all = new ArrayList<>(a);
    all.addAll(b);
    return all;
  }
}
