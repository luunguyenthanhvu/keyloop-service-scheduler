package vuluu.com.keyloopservicescheduler.booking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static vuluu.com.keyloopservicescheduler.booking.service.TestEntities.appointment;
import static vuluu.com.keyloopservicescheduler.booking.service.TestEntities.bay;
import static vuluu.com.keyloopservicescheduler.booking.service.TestEntities.customer;
import static vuluu.com.keyloopservicescheduler.booking.service.TestEntities.dealership;
import static vuluu.com.keyloopservicescheduler.booking.service.TestEntities.serviceType;
import static vuluu.com.keyloopservicescheduler.booking.service.TestEntities.skill;
import static vuluu.com.keyloopservicescheduler.booking.service.TestEntities.technician;
import static vuluu.com.keyloopservicescheduler.booking.service.TestEntities.vehicle;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import vuluu.com.keyloopservicescheduler.booking.web.dto.AppointmentResponse;
import vuluu.com.keyloopservicescheduler.booking.web.dto.StartTimeResponse;
import vuluu.com.keyloopservicescheduler.domain.AppointmentStatus;
import vuluu.com.keyloopservicescheduler.domain.BayType;
import vuluu.com.keyloopservicescheduler.domain.Customer;
import vuluu.com.keyloopservicescheduler.domain.Dealership;

/** Entity -> response record (REQ-3.4, OQ-1). */
class AppointmentMapperTest {

  @Test
  @DisplayName("REQ-3.4/OQ-1/OQ-14: every field mapped; times in UTC and in the dealership's local time")
  void mapsEverything() {
    Dealership hcm = dealership(2, "HCM", "Asia/Ho_Chi_Minh");
    Customer owner = customer(3, "Le Minh Chau");
    var a = appointment(11, hcm, serviceType(2, "ANNUAL", 120, skill(1, "GEN"), BayType.GENERAL),
        vehicle(4, owner), technician(4, hcm), bay(6, hcm, BayType.GENERAL),
        "2027-01-05T01:00:00Z", "2027-01-05T03:30:00Z");

    AppointmentResponse r = new AppointmentMapper().toResponse(a);

    assertThat(r.id()).isEqualTo(11);
    assertThat(r.status()).isEqualTo("CONFIRMED");
    assertThat(r.startTime()).isEqualTo(Instant.parse("2027-01-05T01:00:00Z"));
    assertThat(r.endTime()).isEqualTo(Instant.parse("2027-01-05T03:30:00Z"));
    assertThat(r.localStartTime()).isEqualTo(LocalDateTime.parse("2027-01-05T08:00"));
    assertThat(r.localEndTime()).isEqualTo(LocalDateTime.parse("2027-01-05T10:30"));
    assertThat(r.timeZone()).isEqualTo("Asia/Ho_Chi_Minh");
    assertThat(r.dealership()).isEqualTo(new AppointmentResponse.Ref(2, "HCM"));
    assertThat(r.serviceType()).isEqualTo(new AppointmentResponse.ServiceTypeRef(2, "ANNUAL", "ANNUAL name"));
    assertThat(r.vehicle()).isEqualTo(new AppointmentResponse.VehicleRef(4, "WVWZZZ1JZXW000004", "VW", "Golf"));
    assertThat(r.customer()).isEqualTo(new AppointmentResponse.Ref(3, "Le Minh Chau"));
    assertThat(r.technician()).isEqualTo(new AppointmentResponse.Ref(4, "Tech 4"));
    assertThat(r.serviceBay()).isEqualTo(new AppointmentResponse.Ref(6, "Bay 6"));
    assertThat(r.createdAt()).isEqualTo(Instant.parse("2027-01-04T00:00:00Z"));
    assertThat(r.cancelledAt()).as("D4-2 null while CONFIRMED").isNull();
  }

  @Test
  @DisplayName("OQ-19/D4-2: a cancelled appointment maps status CANCELLED and cancelledAt")
  void mapsCancellation() {
    Dealership ldn = dealership(1, "London", "Europe/London");
    var a = appointment(1, ldn, serviceType(1, "OIL", 60, skill(1, "GEN"), BayType.GENERAL),
        vehicle(1, customer(1, "Owner")), technician(1, ldn), bay(1, ldn, BayType.GENERAL),
        "2027-01-05T09:00:00Z", "2027-01-05T10:00:00Z");
    a.setStatus(AppointmentStatus.CANCELLED);
    a.setCancelledAt(Instant.parse("2027-01-04T00:00:00Z"));

    AppointmentResponse r = new AppointmentMapper().toResponse(a);

    assertThat(r.status()).isEqualTo("CANCELLED");
    assertThat(r.cancelledAt()).isEqualTo(Instant.parse("2027-01-04T00:00:00Z"));
  }

  @Test
  @DisplayName("OQ-1/D4-7: a start time carries UTC instants and local times with the offset at that instant")
  void mapsStartTimeWithOffset() {
    TimeSlot summer = new TimeSlot(Instant.parse("2027-06-01T08:00:00Z"), Instant.parse("2027-06-01T09:00:00Z"),
        ZoneId.of("Europe/London"));

    StartTimeResponse r = new AppointmentMapper().toStartTime(summer);

    assertThat(r.startTime()).isEqualTo(Instant.parse("2027-06-01T08:00:00Z"));
    assertThat(r.endTime()).isEqualTo(Instant.parse("2027-06-01T09:00:00Z"));
    assertThat(r.localStartTime()).isEqualTo(OffsetDateTime.parse("2027-06-01T09:00+01:00"));
    assertThat(r.localEndTime()).isEqualTo(OffsetDateTime.parse("2027-06-01T10:00+01:00"));
  }

  @Test
  @DisplayName("OQ-14: the customer comes from the appointment snapshot, not the vehicle's current owner")
  void customerIsSnapshot() {
    Dealership ldn = dealership(1, "London", "Europe/London");
    var a = appointment(1, ldn, serviceType(1, "OIL", 60, skill(1, "GEN"), BayType.GENERAL),
        vehicle(1, customer(1, "Old owner")), technician(1, ldn), bay(1, ldn, BayType.GENERAL),
        "2027-01-05T09:00:00Z", "2027-01-05T10:00:00Z");
    a.getVehicle().setOwner(customer(2, "New owner"));

    assertThat(new AppointmentMapper().toResponse(a).customer().name()).isEqualTo("Old owner");
  }
}
