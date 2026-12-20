package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Pure rule checks with a fixed clock. "Now" is Mon 2027-01-04 00:00 UTC. */
class BookingRulesTest {

  private static final ZoneId SAIGON = ZoneId.of("Asia/Ho_Chi_Minh"); // UTC+7, no DST
  private static final ZoneId LONDON = ZoneId.of("Europe/London");
  private static final Instant NOW = Instant.parse("2027-01-04T00:00:00Z");
  private final BookingRules rules = new BookingRules(Clock.fixed(NOW, ZoneOffset.UTC));

  private static OffsetDateTime saigon(String localDateTime) {
    return java.time.LocalDateTime.parse(localDateTime).atZone(SAIGON).toOffsetDateTime();
  }

  private static ErrorCode codeOf(Runnable r) {
    try {
      r.run();
      return null;
    } catch (BookingException e) {
      return e.code();
    }
  }

  @Test
  void computesEndFromDurationNeverFromClient() {
    BookingSlot slot = rules.validateNewBooking(SAIGON, saigon("2027-01-05T09:00"), 90);
    assertThat(slot.startAt()).isEqualTo(Instant.parse("2027-01-05T02:00:00Z"));
    assertThat(slot.endAt()).isEqualTo(Instant.parse("2027-01-05T03:30:00Z"));
  }

  @ParameterizedTest(name = "{0} -> {1}")
  @CsvSource({
      "2027-01-05T09:00, ",                       // on grid
      "2027-01-05T09:45, ",
      "2027-01-05T09:10, START_TIME_NOT_ON_GRID",
      "2027-01-05T09:00:30, START_TIME_NOT_ON_GRID",
  })
  void startMustBeOnTheGrid(String local, ErrorCode expected) {
    assertThat(codeOf(() -> rules.validateNewBooking(SAIGON, saigon(local), 60))).isEqualTo(expected);
  }

  @Test
  void gridIsCheckedInDealershipLocalTime() {
    // 09:00 in Saigon given with a +05:30 offset is 07:30+05:30 -> still on the grid locally.
    OffsetDateTime sameInstantOtherOffset = saigon("2027-01-05T09:00").withOffsetSameInstant(ZoneOffset.ofHoursMinutes(5, 30));
    assertThat(codeOf(() -> rules.validateNewBooking(SAIGON, sameInstantOtherOffset, 60))).isNull();
  }

  @ParameterizedTest(name = "{0} for {1} min -> {2}")
  @CsvSource({
      "2027-01-05T08:00, 60, ",                       // opens 08:00
      "2027-01-05T17:00, 60, ",                       // ends exactly at 18:00
      "2027-01-05T07:45, 60, OUTSIDE_OPENING_HOURS",  // starts before opening
      "2027-01-05T17:15, 60, OUTSIDE_OPENING_HOURS",  // runs past closing
      "2027-01-09T10:00, 60, OUTSIDE_OPENING_HOURS",  // Saturday
      "2027-01-10T10:00, 60, OUTSIDE_OPENING_HOURS",  // Sunday
  })
  void mustFitInOpeningHours(String local, int minutes, ErrorCode expected) {
    assertThat(codeOf(() -> rules.validateNewBooking(SAIGON, saigon(local), minutes))).isEqualTo(expected);
  }

  @Test
  void rejectsStartInThePast() {
    assertThat(codeOf(() -> rules.validateNewBooking(SAIGON, saigon("2027-01-04T06:45"), 15)))
        .isEqualTo(ErrorCode.START_TIME_IN_PAST); // 06:45+07 = 23:45Z the day before NOW
  }

  @Test
  void horizonIsNinetyDays() {
    // NOW + 90 days = 2027-04-04T00:00Z (a Sunday 07:00 in Saigon); check both sides with weekdays.
    assertThat(codeOf(() -> rules.validateNewBooking(SAIGON, saigon("2027-04-02T09:00"), 60))).isNull();
    assertThat(codeOf(() -> rules.validateNewBooking(SAIGON, saigon("2027-04-05T09:00"), 60)))
        .isEqualTo(ErrorCode.START_TIME_BEYOND_HORIZON);
  }

  @Test
  void openingHoursFollowDaylightSavingInLondon() {
    // 2027-03-29 is the Monday after the UK clocks change (BST, UTC+1). 08:00 local = 07:00Z.
    OffsetDateTime start = OffsetDateTime.parse("2027-03-29T07:00:00Z");
    BookingSlot slot = rules.validateNewBooking(LONDON, start, 60);
    assertThat(slot.startAt()).isEqualTo(Instant.parse("2027-03-29T07:00:00Z"));
    // The same UTC time one week earlier (GMT) is 07:00 local: before opening.
    assertThat(codeOf(() -> rules.validateNewBooking(LONDON, OffsetDateTime.parse("2027-03-22T07:00:00Z"), 60)))
        .isEqualTo(ErrorCode.OUTSIDE_OPENING_HOURS);
  }

  @Test
  void cancellationOnlyBeforeStart() {
    rules.checkCancellable(NOW.plusSeconds(60));
    assertThatThrownBy(() -> rules.checkCancellable(NOW))
        .isInstanceOfSatisfying(BookingException.class,
            e -> assertThat(e.code()).isEqualTo(ErrorCode.APPOINTMENT_ALREADY_STARTED));
  }
}
