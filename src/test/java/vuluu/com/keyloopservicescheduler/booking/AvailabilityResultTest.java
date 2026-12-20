package vuluu.com.keyloopservicescheduler.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class AvailabilityResultTest {

  @Test
  void bookableWhenTechnicianAndBayFreeAndVehicleClear() {
    AvailabilityResult r = new AvailabilityResult(List.of(1L), List.of(2L), List.of());
    assertThat(r.bookable()).isTrue();
    assertThat(r.reasons()).isEmpty();
    assertThat(r.conflictingAppointmentId()).isNull();
  }

  @Test
  void listsEveryApplicableReasonInAFixedOrder() {
    AvailabilityResult r = new AvailabilityResult(List.of(), List.of(), List.of(7L, 9L));
    assertThat(r.reasons()).containsExactly(
        ReasonCode.NO_QUALIFIED_TECHNICIAN_AVAILABLE, ReasonCode.NO_BAY_AVAILABLE, ReasonCode.VEHICLE_ALREADY_BOOKED);
    assertThat(r.conflictingAppointmentId()).isEqualTo(7L);
  }
}
