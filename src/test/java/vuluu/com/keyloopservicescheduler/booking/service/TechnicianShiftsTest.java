package vuluu.com.keyloopservicescheduler.booking.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import vuluu.com.keyloopservicescheduler.domain.BusyTime;

/**
 * The shift rule without a database (OQ-11, T6.1, D6-1..D6-3): {@link TechnicianShifts} and its use in the slot
 * engine's pure step. Tuesday 2027-01-05; London is UTC in January, Ho Chi Minh is UTC+7.
 */
class TechnicianShiftsTest {

  static final ZoneId LONDON = ZoneId.of("Europe/London");
  static final long ALICE = 1;
  static final long BEN = 2;

  /** Alice works Tuesday 08:00-13:00 only; Ben has no shift row. */
  static final TechnicianShifts SHIFTS = new TechnicianShifts(Map.of(ALICE, List.of(
      shift(DayOfWeek.TUESDAY, "08:00", "13:00"))));

  static OpeningInterval shift(DayOfWeek day, String starts, String ends) {
    return new OpeningInterval(day, LocalTime.parse(starts), LocalTime.parse(ends));
  }

  /** A London slot on Tuesday 2027-01-05, local = UTC. */
  static TimeSlot tue(String start, String end) {
    return new TimeSlot(Instant.parse("2027-01-05T" + start + ":00Z"), Instant.parse("2027-01-05T" + end + ":00Z"),
        LONDON);
  }

  @Nested
  @DisplayName("T6.1/OQ-11: allows")
  class Allows {

    @Test
    @DisplayName("T6.1: inside the shift (also exactly filling its end, half-open OQ-2) -> allowed")
    void insideShift() {
      assertThat(SHIFTS.allows(ALICE, tue("09:00", "10:00"))).isTrue();
      assertThat(SHIFTS.allows(ALICE, tue("08:00", "09:00"))).as("starts at the shift start").isTrue();
      assertThat(SHIFTS.allows(ALICE, tue("12:00", "13:00"))).as("ends at the shift end").isTrue();
    }

    @Test
    @DisplayName("T6.1: starts before the shift -> not allowed")
    void startsBeforeShift() {
      TechnicianShifts late = new TechnicianShifts(Map.of(ALICE, List.of(shift(DayOfWeek.TUESDAY, "10:00", "17:00"))));

      assertThat(late.allows(ALICE, tue("09:45", "10:45"))).isFalse();
    }

    @Test
    @DisplayName("T6.1: ends after the shift -> not allowed")
    void endsAfterShift() {
      assertThat(SHIFTS.allows(ALICE, tue("12:15", "13:15"))).isFalse();
      assertThat(SHIFTS.allows(ALICE, tue("14:00", "15:00"))).as("wholly after").isFalse();
    }

    @Test
    @DisplayName("D6-1: a technician without any shift row behaves as before Phase 6 (always allowed by this rule)")
    void noShiftRows() {
      assertThat(SHIFTS.allows(BEN, tue("14:00", "15:00"))).isTrue();
      assertThat(TechnicianShifts.NONE.allows(ALICE, tue("14:00", "15:00"))).isTrue();
    }

    @Test
    @DisplayName("D6-1: with shift rows, a weekday without a row is a day off")
    void dayWithoutRowIsOff() {
      TimeSlot wednesday = new TimeSlot(Instant.parse("2027-01-06T09:00:00Z"), Instant.parse("2027-01-06T10:00:00Z"),
          LONDON);

      assertThat(SHIFTS.allows(ALICE, wednesday)).isFalse();
    }

    @Test
    @DisplayName("T6.1/OQ-3: split shift: the slot must fit ONE interval, not span the gap")
    void splitShift() {
      TechnicianShifts split = new TechnicianShifts(Map.of(ALICE, List.of(
          shift(DayOfWeek.TUESDAY, "08:00", "12:00"), shift(DayOfWeek.TUESDAY, "13:00", "17:00"))));

      assertThat(split.allows(ALICE, tue("13:00", "14:00"))).isTrue();
      assertThat(split.allows(ALICE, tue("11:30", "13:30"))).as("spans the break").isFalse();
    }

    @Test
    @DisplayName("T6.1/OQ-1: shifts are local time: Ho Chi Minh 08:00-13:00 local is 01:00-06:00 UTC")
    void localTime() {
      ZoneId hcm = ZoneId.of("Asia/Ho_Chi_Minh");
      TimeSlot localNine = new TimeSlot(Instant.parse("2027-01-05T02:00:00Z"), Instant.parse("2027-01-05T03:00:00Z"),
          hcm);
      TimeSlot localFourteen = new TimeSlot(Instant.parse("2027-01-05T07:00:00Z"),
          Instant.parse("2027-01-05T08:00:00Z"), hcm);

      assertThat(SHIFTS.allows(ALICE, localNine)).isTrue();
      assertThat(SHIFTS.allows(ALICE, localFourteen)).isFalse();
    }

    @Test
    @DisplayName("D6-2/F1.6/F1.8c: onShift keeps the order of the free list and drops off-shift technicians")
    void onShift() {
      assertThat(SHIFTS.onShift(List.of(ALICE, BEN), tue("09:00", "10:00"))).containsExactly(ALICE, BEN);
      assertThat(SHIFTS.onShift(List.of(ALICE, BEN), tue("14:00", "15:00"))).containsExactly(BEN);
    }
  }

  @Nested
  @DisplayName("T6.1/D6-2: the slot engine's pure step uses the same rule")
  class Engine {

    final TimeSlot morning = tue("09:00", "10:00");
    final TimeSlot afternoon = tue("14:00", "15:00");

    @Test
    @DisplayName("T6.1: the only qualified technician is off shift in the afternoon -> only the morning is free")
    void offShiftTechnicianDoesNotCount() {
      DayLoad load = new DayLoad(List.of(idle(ALICE)), List.of(idle(10)), List.of());

      assertThat(SlotFinder.free(List.of(morning, afternoon), load, SHIFTS)).containsExactly(morning);
    }

    @Test
    @DisplayName("D6-1: a second technician without shifts covers the afternoon")
    void technicianWithoutShiftCovers() {
      DayLoad load = new DayLoad(List.of(idle(ALICE), idle(BEN)), List.of(idle(10)), List.of());

      assertThat(SlotFinder.free(List.of(morning, afternoon), load, SHIFTS)).containsExactly(morning, afternoon);
    }

    @Test
    @DisplayName("T6.1: on shift but busy is still not free; off shift and idle is not free either")
    void busyAndOffShift() {
      DayLoad load = new DayLoad(
          List.of(new BusyTime(ALICE, morning.startAt(), morning.endAt())), List.of(idle(10)), List.of());

      assertThat(SlotFinder.free(List.of(morning, afternoon), load, SHIFTS)).isEmpty();
    }

    @Test
    @DisplayName("D6-1: without shifts the engine is unchanged (the two-argument form)")
    void withoutShifts() {
      DayLoad load = new DayLoad(List.of(idle(ALICE)), List.of(idle(10)), List.of());

      assertThat(SlotFinder.free(List.of(morning, afternoon), load)).containsExactly(morning, afternoon);
    }

    BusyTime idle(long id) {
      return new BusyTime(id, null, null);
    }
  }
}
