package vuluu.com.keyloopservicescheduler.booking.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import vuluu.com.keyloopservicescheduler.common.error.ErrorCode;

class AvailabilityResultTest {

  @Test
  @DisplayName("REQ-2.1: a free technician, a free bay and no vehicle clash -> bookable, no reasons")
  void bookable() {
    AvailabilityResult r = new AvailabilityResult(List.of(1L), List.of(2L), List.of());
    assertThat(r.bookable()).isTrue();
    assertThat(r.reasons()).isEmpty();
    assertThat(r.conflictingAppointmentId()).isNull();
  }

  @Test
  @DisplayName("OQ-6: every reason that applies is listed, in a fixed order")
  void allReasons() {
    AvailabilityResult r = new AvailabilityResult(List.of(), List.of(), List.of(7L, 9L));
    assertThat(r.bookable()).isFalse();
    assertThat(r.reasons()).containsExactly(
        ErrorCode.NO_QUALIFIED_TECHNICIAN_AVAILABLE, ErrorCode.NO_BAY_AVAILABLE, ErrorCode.VEHICLE_ALREADY_BOOKED);
  }

  @Test
  @DisplayName("REQ-2.3: only the technician is missing -> exactly NO_QUALIFIED_TECHNICIAN_AVAILABLE")
  void onlyTechnicianMissing() {
    assertThat(new AvailabilityResult(List.of(), List.of(2L), List.of()).reasons())
        .containsExactly(ErrorCode.NO_QUALIFIED_TECHNICIAN_AVAILABLE);
  }

  @Test
  @DisplayName("REQ-2.2: only the bay is missing -> exactly NO_BAY_AVAILABLE")
  void onlyBayMissing() {
    assertThat(new AvailabilityResult(List.of(1L), List.of(), List.of()).reasons())
        .containsExactly(ErrorCode.NO_BAY_AVAILABLE);
  }

  @Test
  @DisplayName("OQ-20: resources free but the vehicle is booked -> not bookable, VEHICLE_ALREADY_BOOKED only")
  void onlyVehicleConflict() {
    AvailabilityResult r = new AvailabilityResult(List.of(1L), List.of(2L), List.of(7L));
    assertThat(r.bookable()).isFalse();
    assertThat(r.reasons()).containsExactly(ErrorCode.VEHICLE_ALREADY_BOOKED);
  }

  @Test
  @DisplayName("OQ-20: conflictingAppointmentId is the oldest overlapping appointment of the vehicle")
  void conflictingAppointment() {
    assertThat(new AvailabilityResult(List.of(1L), List.of(2L), List.of(7L, 9L)).conflictingAppointmentId())
        .isEqualTo(7L);
  }
}
