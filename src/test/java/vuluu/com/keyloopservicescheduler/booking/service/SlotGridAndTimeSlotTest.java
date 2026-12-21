package vuluu.com.keyloopservicescheduler.booking.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** SlotGrid (OQ-5), TimeSlot (OQ-1, OQ-2) and ByIdCandidateOrdering (OQ-8). */
class SlotGridAndTimeSlotTest {

  @Test
  @DisplayName("OQ-5: the grid is 15 minutes, the same number as the DB CHECKs (900 s)")
  void gridIsFifteenMinutes() {
    assertThat(SlotGrid.MINUTES).isEqualTo(15);
    assertThat(SlotGrid.MINUTES * 60).isEqualTo(900);
  }

  @ParameterizedTest(name = "{0}")
  @ValueSource(strings = {"2027-01-05T00:00", "2027-01-05T09:15", "2027-01-05T09:30", "2027-01-05T23:45"})
  @DisplayName("OQ-5: :00, :15, :30, :45 with zero seconds are on the grid")
  void onGrid(String local) {
    assertThat(SlotGrid.isOnGrid(LocalDateTime.parse(local))).isTrue();
  }

  @ParameterizedTest(name = "{0}")
  @ValueSource(strings = {"2027-01-05T09:01", "2027-01-05T09:14", "2027-01-05T09:50",
      "2027-01-05T09:15:01", "2027-01-05T09:15:00.000000001"})
  @DisplayName("OQ-5: other minutes, any second or any nano are off the grid")
  void offGrid(String local) {
    assertThat(SlotGrid.isOnGrid(LocalDateTime.parse(local))).isFalse();
  }

  @Test
  @DisplayName("OQ-1: TimeSlot converts the UTC instants to dealership-local times")
  void localTimes() {
    TimeSlot slot = new TimeSlot(Instant.parse("2027-01-05T01:00:00Z"), Instant.parse("2027-01-05T03:30:00Z"),
        ZoneId.of("Asia/Ho_Chi_Minh"));

    assertThat(slot.localStart()).isEqualTo(LocalDateTime.parse("2027-01-05T08:00"));
    assertThat(slot.localEnd()).isEqualTo(LocalDateTime.parse("2027-01-05T10:30"));
  }

  @Test
  @DisplayName("OQ-1: local time follows DST (London summer = UTC+1)")
  void localTimesInSummer() {
    TimeSlot slot = new TimeSlot(Instant.parse("2027-06-08T08:00:00Z"), Instant.parse("2027-06-08T09:00:00Z"),
        ZoneId.of("Europe/London"));

    assertThat(slot.localStart()).isEqualTo(LocalDateTime.parse("2027-06-08T09:00"));
  }

  @Test
  @DisplayName("OQ-8: ByIdCandidateOrdering tries the lowest id first and does not change its input")
  void byIdOrdering() {
    ByIdCandidateOrdering ordering = new ByIdCandidateOrdering();
    List<Long> input = List.of(9L, 2L, 5L);

    assertThat(ordering.technicians(input)).containsExactly(2L, 5L, 9L);
    assertThat(ordering.bays(input)).containsExactly(2L, 5L, 9L);
    assertThat(input).containsExactly(9L, 2L, 5L);
    assertThat(ordering.technicians(List.of())).isEmpty();
  }
}
