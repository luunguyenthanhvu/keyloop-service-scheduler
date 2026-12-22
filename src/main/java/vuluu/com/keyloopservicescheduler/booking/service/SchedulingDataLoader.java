package vuluu.com.keyloopservicescheduler.booking.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vuluu.com.keyloopservicescheduler.common.error.BusinessException;
import vuluu.com.keyloopservicescheduler.common.error.Resource;
import vuluu.com.keyloopservicescheduler.domain.AppointmentRepository;
import vuluu.com.keyloopservicescheduler.domain.Dealership;
import vuluu.com.keyloopservicescheduler.domain.DealershipOpeningHoursRepository;
import vuluu.com.keyloopservicescheduler.domain.DealershipRepository;
import vuluu.com.keyloopservicescheduler.domain.DealershipServiceDuration;
import vuluu.com.keyloopservicescheduler.domain.DealershipServiceDurationId;
import vuluu.com.keyloopservicescheduler.domain.DealershipServiceDurationRepository;
import vuluu.com.keyloopservicescheduler.domain.ServiceBayRepository;
import vuluu.com.keyloopservicescheduler.domain.ServiceType;
import vuluu.com.keyloopservicescheduler.domain.ServiceTypeRepository;
import vuluu.com.keyloopservicescheduler.domain.TechnicianRepository;
import vuluu.com.keyloopservicescheduler.domain.TechnicianShiftRepository;
import vuluu.com.keyloopservicescheduler.domain.VehicleRepository;

/**
 * Every database read the scheduling flows share (Phase 4 review, tech lead decision): the inputs of a slot search,
 * the duration and opening-hour lookups used by the booking too (F1.4, F1.5), the technician shifts (T6.1, shared by
 * the booking and the slot engine) and the per-day busy-time load of the slot engine (F4.3, F4.5). {@link SlotFinder}
 * itself only computes. Must run inside a transaction.
 */
@Component
@RequiredArgsConstructor
public class SchedulingDataLoader {

  private final DealershipRepository dealerships;
  private final ServiceTypeRepository serviceTypes;
  private final VehicleRepository vehicles;
  private final DealershipOpeningHoursRepository openingHours;
  private final DealershipServiceDurationRepository durationOverrides;
  private final TechnicianRepository technicians;
  private final ServiceBayRepository bays;
  private final AppointmentRepository appointments;
  private final TechnicianShiftRepository shiftTimes;

  /**
   * F4.3 / F5.3: the search inputs; unknown dealership, service type or vehicle -> 404, in the BR-2 order (D4-4).
   * {@code vehicleId} may be null (listing without the vehicle filter).
   */
  public SlotSearch search(long dealershipId, long serviceTypeId, Long vehicleId) {
    Dealership dealership = dealerships.findById(dealershipId)
        .orElseThrow(() -> BusinessException.notFound(Resource.DEALERSHIP, dealershipId));
    ServiceType serviceType = serviceTypes.findById(serviceTypeId)
        .orElseThrow(() -> BusinessException.notFound(Resource.SERVICE_TYPE, serviceTypeId));
    if (vehicleId != null && !vehicles.existsById(vehicleId)) {
      throw BusinessException.notFound(Resource.VEHICLE, vehicleId);
    }
    return new SlotSearch(dealershipId, serviceTypeId, vehicleId, dealership.zoneId(),
        durationMinutes(dealershipId, serviceType), serviceType.getRequiredSkill().getId(),
        serviceType.getRequiredBayType(), openingIntervals(dealershipId));
  }

  /** F1.4 / F4.3, BR-4 (OQ-4): the dealership's override, else the service type's default. */
  public int durationMinutes(long dealershipId, ServiceType serviceType) {
    Integer override = durationOverrides
        .findById(new DealershipServiceDurationId(dealershipId, serviceType.getId()))
        .map(DealershipServiceDuration::getDurationMinutes)
        .orElse(null);
    return BookingRules.durationMinutes(serviceType.getDefaultDurationMinutes(), override);
  }

  /** F1.5 / F4.3: the dealership's weekly opening intervals (OQ-3), as the pure rule type. */
  public List<OpeningInterval> openingIntervals(long dealershipId) {
    return openingHours.findByDealershipId(dealershipId).stream()
        .map(h -> new OpeningInterval(h.getDayOfWeek(), h.getOpens(), h.getCloses()))
        .toList();
  }

  /**
   * F1.6 / F4.5 / F5.4, T6.1: the weekly shifts of every technician of the dealership, one query (D6-2). Technicians
   * without a row are absent from the result and work the opening hours (D6-1). Callers load it once per request and
   * only when there is something to check (no candidate start, no query).
   */
  public TechnicianShifts shifts(long dealershipId) {
    Map<Long, List<OpeningInterval>> byTechnician = new LinkedHashMap<>();
    shiftTimes.findShiftTimes(dealershipId).forEach(s -> byTechnician
        .computeIfAbsent(s.technicianId(), id -> new ArrayList<>())
        .add(new OpeningInterval(s.day(), s.starts(), s.ends())));
    return new TechnicianShifts(byTechnician);
  }

  /** F4.5: one query per resource type for {@code [from, to)} (OQ-7); no vehicle query without a vehicle. */
  public DayLoad dayLoad(SlotSearch search, Instant from, Instant to) {
    return new DayLoad(
        technicians.findQualifiedWithBusyTimes(search.dealershipId(), search.requiredSkillId(), from, to),
        bays.findWithBusyTimes(search.dealershipId(), search.requiredBayType(), from, to),
        search.vehicleId() == null ? List.of() : appointments.findVehicleBusyTimes(search.vehicleId(), from, to));
  }
}
