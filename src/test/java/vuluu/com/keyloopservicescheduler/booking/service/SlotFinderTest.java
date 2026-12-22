package vuluu.com.keyloopservicescheduler.booking.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import vuluu.com.keyloopservicescheduler.domain.BayType;
import vuluu.com.keyloopservicescheduler.domain.BusyTime;

/**
 * The slot engine without a database (D4-3, T4.2): candidate generation with the shared BookingRules predicates, and
 * the in-memory overlap step. The API-level behaviour (queries, 404/400, T4.3) is in AvailabilityApiIT.
 */
class SlotFinderTest {

  static final ZoneId LONDON = ZoneId.of("Europe/London");

  /** Only {@code candidates} is used here, which needs nothing but the rules (no repositories). */
  static SlotFinder engine(String now) {
    return new SlotFinder(null, null, null, null, null, null, null, null,
        new BookingRules(Clock.fixed(Instant.parse(now), ZoneOffset.UTC)));
  }

  static SlotFinder.Search search(int minutes, List<OpeningInterval> hours) {
    return new SlotFinder.Search(1, 10, null, LONDON, minutes, 100, BayType.GENERAL, hours);
  }

  static OpeningInterval open(DayOfWeek day, String opens, String closes) {
    return new OpeningInterval(day, LocalTime.parse(opens), LocalTime.parse(closes));
  }

  static List<String> localStarts(List<TimeSlot> slots) {
    return slots.stream().map(s -> s.offsetStart().toString()).toList();
  }

  @Nested
  @DisplayName("T4.2/D4-3: candidates use the booking rules")
  class Candidates {

    @Test
    @DisplayName("OQ-3/T4.2: lunch break 12:00-13:00 -> no start whose 60-minute appointment crosses it")
    void lunchBreak() {
      List<TimeSlot> slots = engine("2027-01-04T00:00:00Z").candidates(search(60, List.of(
          open(DayOfWeek.TUESDAY, "08:00", "12:00"), open(DayOfWeek.TUESDAY, "13:00", "17:00"))),
          LocalDate.parse("2027-01-05"));

      assertThat(slots).hasSize(26);
      assertThat(slots.getFirst().localStart().toLocalTime()).isEqualTo(LocalTime.parse("08:00"));
      assertThat(slots).extracting(s -> s.localStart().toLocalTime().toString())
          .contains("11:00", "13:00", "16:00")
          .doesNotContain("11:15", "11:45", "12:00", "12:45", "16:15");
    }

    @Test
    @DisplayName("OQ-4/T4.2: a longer duration moves the last start of the day earlier")
    void durationMovesLastStart() {
      List<OpeningInterval> hours = List.of(open(DayOfWeek.TUESDAY, "08:00", "17:00"));
      LocalDate tue = LocalDate.parse("2027-01-05");

      assertThat(engine("2027-01-04T00:00:00Z").candidates(search(60, hours), tue).getLast()
          .localStart().toLocalTime()).isEqualTo(LocalTime.parse("16:00"));
      assertThat(engine("2027-01-04T00:00:00Z").candidates(search(150, hours), tue).getLast()
          .localStart().toLocalTime()).isEqualTo(LocalTime.parse("14:30"));
    }

    @Test
    @DisplayName("OQ-3/D4-4: a closed day has no candidate")
    void closedDay() {
      assertThat(engine("2027-01-04T00:00:00Z").candidates(
          search(60, List.of(open(DayOfWeek.MONDAY, "08:00", "17:00"))), LocalDate.parse("2027-01-05"))).isEmpty();
    }

    @Test
    @DisplayName("OQ-21/G1/D4-4: today's starts at or before now are not candidates")
    void startsBeforeNow() {
      List<TimeSlot> slots = engine("2027-01-05T10:00:00Z").candidates(
          search(60, List.of(open(DayOfWeek.TUESDAY, "08:00", "17:00"))), LocalDate.parse("2027-01-05"));

      assertThat(slots.getFirst().startAt()).isEqualTo(Instant.parse("2027-01-05T10:15:00Z"));
    }

    @Test
    @DisplayName("OQ-21/G2/D4-4: beyond now + 90 days nothing; the horizon day keeps starts up to now + 90 days")
    void horizon() {
      SlotFinder f = engine("2027-01-04T12:00:00Z");
      List<OpeningInterval> hours = List.of(open(DayOfWeek.SUNDAY, "08:00", "17:00"),
          open(DayOfWeek.MONDAY, "08:00", "17:00"));

      // now + 90 days = 2027-04-04T12:00Z (Sunday, 13:00 BST).
      List<TimeSlot> lastDay = f.candidates(search(60, hours), LocalDate.parse("2027-04-04"));
      assertThat(lastDay.getLast().startAt()).isEqualTo(Instant.parse("2027-04-04T12:00:00Z"));
      assertThat(f.candidates(search(60, hours), LocalDate.parse("2027-04-05"))).isEmpty();
    }

    @Test
    @DisplayName("OQ-1/OQ-5/T4.2: DST spring forward (London 2027-03-28): local grid, 01:00-01:45 do not exist")
    void springForward() {
      List<TimeSlot> slots = engine("2027-03-01T00:00:00Z").candidates(
          search(15, List.of(open(DayOfWeek.SUNDAY, "00:00", "04:00"))), LocalDate.parse("2027-03-28"));

      assertThat(localStarts(slots)).containsExactly(
          "2027-03-28T00:00Z", "2027-03-28T00:15Z", "2027-03-28T00:30Z", "2027-03-28T00:45Z",
          "2027-03-28T02:00+01:00", "2027-03-28T02:15+01:00", "2027-03-28T02:30+01:00", "2027-03-28T02:45+01:00",
          "2027-03-28T03:00+01:00", "2027-03-28T03:15+01:00", "2027-03-28T03:30+01:00", "2027-03-28T03:45+01:00");
      assertThat(slots).extracting(TimeSlot::startAt).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("OQ-1/OQ-5/D4-7: DST fall back (London 2027-10-31): 01:00-01:45 occur twice, told apart by offset")
    void fallBack() {
      List<TimeSlot> slots = engine("2027-10-01T00:00:00Z").candidates(
          search(15, List.of(open(DayOfWeek.SUNDAY, "00:00", "03:00"))), LocalDate.parse("2027-10-31"));

      assertThat(localStarts(slots)).containsExactly(
          "2027-10-31T00:00+01:00", "2027-10-31T00:15+01:00", "2027-10-31T00:30+01:00", "2027-10-31T00:45+01:00",
          "2027-10-31T01:00+01:00", "2027-10-31T01:15+01:00", "2027-10-31T01:30+01:00", "2027-10-31T01:45+01:00",
          "2027-10-31T01:00Z", "2027-10-31T01:15Z", "2027-10-31T01:30Z", "2027-10-31T01:45Z",
          "2027-10-31T02:00Z", "2027-10-31T02:15Z", "2027-10-31T02:30Z", "2027-10-31T02:45Z");
      assertThat(slots).extracting(TimeSlot::startAt).doesNotHaveDuplicates();
      assertThat(slots).allSatisfy(s -> assertThat(s.startAt().getEpochSecond() % 900).isZero());
    }

    @Test
    @DisplayName("OQ-1/OQ-5: an all-day opening on a DST day lists 4 starts fewer (spring) or 4 more (fall) than usual")
    void wholeDstDays() {
      List<OpeningInterval> sundays = List.of(open(DayOfWeek.SUNDAY, "00:00", "23:45"));
      // A 15-minute appointment may start at any quarter hour that ends by 23:45 local.
      assertThat(engine("2027-03-01T00:00:00Z").candidates(search(15, sundays), LocalDate.parse("2027-03-28")))
          .hasSize(95 - 4);
      assertThat(engine("2027-10-01T00:00:00Z").candidates(search(15, sundays), LocalDate.parse("2027-10-31")))
          .hasSize(95 + 4);
    }
  }

  @Nested
  @DisplayName("T4.2/OQ-2/P-2: in-memory overlap")
  class Free {

    final TimeSlot nine = slot("09:00", "10:00");
    final TimeSlot ten = slot("10:00", "11:00");
    final TimeSlot nineThirty = slot("09:30", "10:30");

    static TimeSlot slot(String start, String end) {
      return new TimeSlot(Instant.parse("2027-01-05T" + start + ":00Z"), Instant.parse("2027-01-05T" + end + ":00Z"),
          LONDON);
    }

    static BusyTime busy(long id, String start, String end) {
      return new BusyTime(id, Instant.parse("2027-01-05T" + start + ":00Z"), Instant.parse("2027-01-05T" + end + ":00Z"));
    }

    static BusyTime idle(long id) {
      return new BusyTime(id, null, null);
    }

    @Test
    @DisplayName("OQ-2/P-2: half-open overlap: back-to-back does not overlap, one minute does, containment does")
    void overlapBoundaries() {
      assertThat(nine.overlaps(ten.startAt(), ten.endAt())).isFalse();
      assertThat(ten.overlaps(nine.startAt(), nine.endAt())).isFalse();
      assertThat(nine.overlaps(Instant.parse("2027-01-05T09:59:00Z"), Instant.parse("2027-01-05T11:00:00Z"))).isTrue();
      assertThat(nine.overlaps(Instant.parse("2027-01-05T09:15:00Z"), Instant.parse("2027-01-05T09:30:00Z"))).isTrue();
      assertThat(nine.overlaps(Instant.parse("2027-01-05T08:00:00Z"), Instant.parse("2027-01-05T12:00:00Z"))).isTrue();
    }

    @Test
    @DisplayName("T4.2/OQ-2: the only technician busy 09:00-10:00 removes exactly the overlapping starts")
    void busyTechnician() {
      var load = new SlotFinder.DayLoad(List.of(busy(1, "09:00", "10:00")), List.of(idle(5)), List.of());

      assertThat(SlotFinder.free(List.of(slot("08:00", "09:00"), nine, nineThirty, ten), load))
          .containsExactly(slot("08:00", "09:00"), ten);
    }

    @Test
    @DisplayName("BR-7/T4.2: a second free technician keeps the start")
    void secondTechnician() {
      var load = new SlotFinder.DayLoad(List.of(busy(1, "09:00", "10:00"), idle(2)), List.of(idle(5)), List.of());

      assertThat(SlotFinder.free(List.of(nine), load)).containsExactly(nine);
    }

    @Test
    @DisplayName("BR-8/T4.2: a busy bay removes the start; no qualified technician or no bay at all -> nothing")
    void bays() {
      assertThat(SlotFinder.free(List.of(nine, ten),
          new SlotFinder.DayLoad(List.of(idle(1)), List.of(busy(5, "08:45", "09:15")), List.of())))
          .containsExactly(ten);
      assertThat(SlotFinder.free(List.of(nine), new SlotFinder.DayLoad(List.of(), List.of(idle(5)), List.of())))
          .isEmpty();
      assertThat(SlotFinder.free(List.of(nine), new SlotFinder.DayLoad(List.of(idle(1)), List.of(), List.of())))
          .isEmpty();
    }

    @Test
    @DisplayName("BR-9/OQ-20/T4.2: the vehicle's own appointment removes overlapping starts")
    void vehicle() {
      var load = new SlotFinder.DayLoad(List.of(idle(1)), List.of(idle(5)), List.of(busy(20, "09:30", "10:30")));

      assertThat(SlotFinder.free(List.of(slot("08:00", "09:00"), nine, ten, slot("10:30", "11:30")), load))
          .containsExactly(slot("08:00", "09:00"), slot("10:30", "11:30"));
    }

    @Test
    @DisplayName("D4-7: TimeSlot.offsetStart keeps the offset in force at that instant")
    void offsets() {
      assertThat(nine.offsetStart()).isEqualTo(OffsetDateTime.parse("2027-01-05T09:00Z"));
    }
  }
}
