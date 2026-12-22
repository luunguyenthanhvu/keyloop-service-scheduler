package vuluu.com.keyloopservicescheduler.booking.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The shift rule (OQ-11, T6.1, D6-1..D6-3), pure: the weekly shifts of one dealership's technicians, loaded once per
 * request by {@link SchedulingDataLoader#shifts}. The one predicate every path uses, so "every listed start is
 * bookable" (T4.3) still holds by construction: the pre-check (F1.6), the retry re-query (F1.8c), the day listing (F4)
 * and the suggestions (F5).
 *
 * <ul>
 *   <li>A technician with no shift row at all works whenever the dealership is open (D6-1): {@link #allows} is true,
 *       and the opening-hours rule (BR-6) still applies.</li>
 *   <li>A technician with rows works only inside them: the appointment must fit inside ONE shift interval of that
 *       weekday, in dealership local time, with the same predicate as the opening hours
 *       ({@link BookingRules#fitsOneInterval}). A shift has the same shape as an opening interval, so the same type
 *       {@link OpeningInterval} holds it.</li>
 *   <li>Checked in the application only (D6-3): a qualified technician who is off shift counts as "not available", so
 *       the 409 reason stays NO_QUALIFIED_TECHNICIAN_AVAILABLE.</li>
 * </ul>
 */
public record TechnicianShifts(Map<Long, List<OpeningInterval>> byTechnician) {

  /** No technician has a shift row: everybody works the opening hours (the behaviour before Phase 6). */
  public static final TechnicianShifts NONE = new TechnicianShifts(Map.of());

  public TechnicianShifts {
    Map<Long, List<OpeningInterval>> copy = new LinkedHashMap<>();
    byTechnician.forEach((id, shifts) -> copy.put(id, List.copyOf(shifts)));
    byTechnician = Map.copyOf(copy);
  }

  /** True if the technician works during the whole slot: no shift rows at all (D6-1), or the slot fits one shift. */
  public boolean allows(long technicianId, TimeSlot slot) {
    List<OpeningInterval> shifts = byTechnician.get(technicianId);
    return shifts == null || BookingRules.fitsOneInterval(slot, shifts);
  }

  /** The technicians that work during the whole slot, in the given order (F1.6, F1.8c). */
  public List<Long> onShift(List<Long> technicianIds, TimeSlot slot) {
    return technicianIds.stream().filter(id -> allows(id, slot)).toList();
  }
}
