package vuluu.com.keyloopservicescheduler.booking.service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import org.springframework.stereotype.Component;
import vuluu.com.keyloopservicescheduler.booking.web.dto.AppointmentResponse;
import vuluu.com.keyloopservicescheduler.booking.web.dto.StartTimeResponse;
import vuluu.com.keyloopservicescheduler.domain.Appointment;

/**
 * Entity -> response DTO, written by hand (no MapStruct). Lives in booking.service so booking.web never sees an entity
 * (P-8 revised, option b; checked by ArchitectureTest). Call it inside a transaction or on a fetch-joined entity.
 */
@Component
public class AppointmentMapper {

  public AppointmentResponse toResponse(Appointment a) {
    ZoneId zone = a.getDealership().zoneId();
    return new AppointmentResponse(
        a.getId(),
        a.getStatus().name(),
        a.getStartAt(),
        a.getEndAt(),
        LocalDateTime.ofInstant(a.getStartAt(), zone),
        LocalDateTime.ofInstant(a.getEndAt(), zone),
        zone.getId(),
        new AppointmentResponse.Ref(a.getDealership().getId(), a.getDealership().getName()),
        new AppointmentResponse.ServiceTypeRef(
            a.getServiceType().getId(), a.getServiceType().getCode(), a.getServiceType().getName()),
        new AppointmentResponse.VehicleRef(
            a.getVehicle().getId(), a.getVehicle().getVin(), a.getVehicle().getMake(), a.getVehicle().getModel()),
        new AppointmentResponse.Ref(a.getCustomer().getId(), a.getCustomer().getFullName()),
        new AppointmentResponse.Ref(a.getTechnician().getId(), a.getTechnician().getName()),
        new AppointmentResponse.Ref(a.getServiceBay().getId(), a.getServiceBay().getName()),
        a.getCreatedAt(),
        a.getCancelledAt());
  }

  /** A bookable start for the listing and the 409 suggestions (OQ-7, OQ-6), local times with offset (D4-7). */
  public StartTimeResponse toStartTime(TimeSlot slot) {
    return new StartTimeResponse(slot.startAt(), slot.endAt(), slot.offsetStart(), slot.offsetEnd());
  }
}
