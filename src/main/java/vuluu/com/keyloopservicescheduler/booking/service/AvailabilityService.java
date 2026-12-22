package vuluu.com.keyloopservicescheduler.booking.service;

import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vuluu.com.keyloopservicescheduler.booking.web.dto.DayAvailabilityResponse;

/**
 * Day availability, flow F4 (OQ-7, T4.2; steps in docs/architecture/flows/f4-day-availability.md). The computation
 * is {@link SlotFinder#day}, the same engine the 409 suggestions use (D4-3).
 */
@Service
public class AvailabilityService {

  private final SchedulingDataLoader loader;
  private final SlotFinder slotFinder;
  private final AppointmentMapper mapper;

  public AvailabilityService(SchedulingDataLoader loader, SlotFinder slotFinder, AppointmentMapper mapper) {
    this.loader = loader;
    this.slotFinder = slotFinder;
    this.mapper = mapper;
  }

  /**
   * F4.3 unknown dealership, service type or vehicle -> 404; F4.4-F4.6 every bookable start of the local day. A day
   * in the past, beyond the horizon or closed gives an empty list, never an error (D4-4).
   */
  @Transactional(readOnly = true)
  public DayAvailabilityResponse day(long dealershipId, long serviceTypeId, LocalDate date, Long vehicleId) {
    SlotSearch search = loader.search(dealershipId, serviceTypeId, vehicleId);
    return new DayAvailabilityResponse(dealershipId, serviceTypeId, vehicleId, date, search.zone().getId(),
        search.durationMinutes(), slotFinder.day(search, date).stream().map(mapper::toStartTime).toList());
  }
}
