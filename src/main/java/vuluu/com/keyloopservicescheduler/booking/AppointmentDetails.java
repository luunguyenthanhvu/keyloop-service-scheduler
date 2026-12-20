package vuluu.com.keyloopservicescheduler.booking;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import vuluu.com.keyloopservicescheduler.domain.Appointment;

/** API view of an appointment. Times are UTC instants plus the dealership-local equivalents (OQ-1). */
public record AppointmentDetails(
    long id,
    String status,
    Ref dealership,
    Ref customer,
    VehicleRef vehicle,
    ServiceTypeRef serviceType,
    Ref technician,
    BayRef serviceBay,
    Instant startTime,
    Instant endTime,
    LocalDateTime localStartTime,
    LocalDateTime localEndTime,
    String timeZone,
    Instant createdAt,
    Instant cancelledAt) {

  public record Ref(long id, String name) {
  }

  public record VehicleRef(long id, String vin, String make, String model) {
  }

  public record ServiceTypeRef(long id, String code, String name, int durationMinutes) {
  }

  public record BayRef(long id, String name, String bayType) {
  }

  static AppointmentDetails from(Appointment a) {
    ZoneId zone = a.getDealership().zoneId();
    return new AppointmentDetails(
        a.getId(),
        a.getStatus().name(),
        new Ref(a.getDealership().getId(), a.getDealership().getName()),
        new Ref(a.getCustomer().getId(), a.getCustomer().getName()),
        new VehicleRef(a.getVehicle().getId(), a.getVehicle().getVin(), a.getVehicle().getMake(),
            a.getVehicle().getModel()),
        new ServiceTypeRef(a.getServiceType().getId(), a.getServiceType().getCode(),
            a.getServiceType().getName(), a.getServiceType().getDurationMinutes()),
        new Ref(a.getTechnician().getId(), a.getTechnician().getName()),
        new BayRef(a.getServiceBay().getId(), a.getServiceBay().getName(),
            a.getServiceBay().getBayType().name()),
        a.getStartAt(),
        a.getEndAt(),
        LocalDateTime.ofInstant(a.getStartAt(), zone),
        LocalDateTime.ofInstant(a.getEndAt(), zone),
        zone.getId(),
        a.getCreatedAt(),
        a.getCancelledAt());
  }
}
