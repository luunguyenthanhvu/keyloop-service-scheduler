package vuluu.com.keyloopservicescheduler.booking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import vuluu.com.keyloopservicescheduler.domain.AppointmentRepository;
import vuluu.com.keyloopservicescheduler.domain.BayType;
import vuluu.com.keyloopservicescheduler.domain.ServiceBayRepository;
import vuluu.com.keyloopservicescheduler.domain.ServiceType;
import vuluu.com.keyloopservicescheduler.domain.TechnicianRepository;

/**
 * T2.3: the checker asks the three queries with the right dealership, skill, bay type, vehicle and [start, end).
 * The queries themselves are proven against PostgreSQL in AppointmentApiIT (overlap boundaries, OQ-12 isolation).
 */
class AvailabilityCheckerTest {

  final TechnicianRepository technicians = mock(TechnicianRepository.class);
  final ServiceBayRepository bays = mock(ServiceBayRepository.class);
  final AppointmentRepository appointments = mock(AppointmentRepository.class);
  final AvailabilityChecker checker = new AvailabilityChecker(technicians, bays, appointments);

  static final Instant START = Instant.parse("2027-01-05T09:00:00Z");
  static final Instant END = Instant.parse("2027-01-05T10:30:00Z");
  static final TimeSlot SLOT = new TimeSlot(START, END, ZoneId.of("Europe/London"));

  @Test
  @DisplayName("REQ-2.1/OQ-9/OQ-10/OQ-20: required skill and bay type of the service type, same slot for all three")
  void queriesWithServiceTypeRequirements() {
    ServiceType ev = TestEntities.serviceType(3, "EV", 90, TestEntities.skill(2, "EV"), BayType.EV);
    when(technicians.findFreeQualifiedIds(1L, 2L, START, END)).thenReturn(List.of(5L));
    when(bays.findFreeIds(1L, BayType.EV, START, END)).thenReturn(List.of(3L, 4L));
    when(appointments.findOverlappingIdsForVehicle(7L, START, END)).thenReturn(List.of());

    AvailabilityResult r = checker.check(1L, ev, 7L, SLOT);

    assertThat(r.freeTechnicianIds()).containsExactly(5L);
    assertThat(r.freeBayIds()).containsExactly(3L, 4L);
    assertThat(r.vehicleConflictIds()).isEmpty();
    assertThat(r.bookable()).isTrue();
    verify(technicians).findFreeQualifiedIds(1L, 2L, START, END);
    verify(bays).findFreeIds(1L, BayType.EV, START, END);
    verify(appointments).findOverlappingIdsForVehicle(7L, START, END);
  }

  @Test
  @DisplayName("OQ-6: all three queries run even when the first finds nothing, so every reason can be reported")
  void allQueriesAlwaysRun() {
    ServiceType oil = TestEntities.serviceType(1, "OIL", 60, TestEntities.skill(1, "GEN"), BayType.GENERAL);
    when(technicians.findFreeQualifiedIds(1L, 1L, START, END)).thenReturn(List.of());
    when(bays.findFreeIds(1L, BayType.GENERAL, START, END)).thenReturn(List.of());
    when(appointments.findOverlappingIdsForVehicle(7L, START, END)).thenReturn(List.of(99L));

    AvailabilityResult r = checker.check(1L, oil, 7L, SLOT);

    assertThat(r.reasons()).hasSize(3);
    assertThat(r.conflictingAppointmentId()).isEqualTo(99L);
  }
}
