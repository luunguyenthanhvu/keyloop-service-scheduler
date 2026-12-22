package vuluu.com.keyloopservicescheduler.booking.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import vuluu.com.keyloopservicescheduler.domain.BusyTime;

/**
 * The one slot engine (D4-3): the day listing F4 (OQ-7, T4.2) and the 409 suggestions F5 (OQ-6, T4.4) both call it,
 * so "every listed start is bookable" (T4.3) holds by construction, not by a second copy of the rules. It only
 * computes; every database read goes through {@link SchedulingDataLoader}.
 *
 * <ul>
 *   <li>Candidates: every UTC instant on the 15-minute step from the local start of the day to the local start of the
 *       next day, so a DST day has 92 or 100 candidate instants, not 96 (OQ-1, OQ-5).</li>
 *   <li>Rules: {@link SlotGrid#isOnGrid}, {@link BookingRules#isWithinWindow} and
 *       {@link BookingRules#fitsOneInterval}: the same code the booking validates with (BR-3, BR-5, BR-6).</li>
 *   <li>Resources: one {@link DayLoad} per day, then overlap per candidate in memory with {@link TimeSlot#overlaps},
 *       the Java form of the P-2 half-open rule (OQ-2).</li>
 * </ul>
 *
 * <p>Must run inside a transaction (read-only is enough). Results are not reservations (OQ-7).
 */
@Component
public class SlotFinder {

  private final SchedulingDataLoader loader;
  private final BookingRules rules;

  public SlotFinder(SchedulingDataLoader loader, BookingRules rules) {
    this.loader = loader;
    this.rules = rules;
  }

  /** F4.4-F4.6: every bookable start of one local day, in time order (OQ-7, D4-4). A closed day costs no query. */
  public List<TimeSlot> day(SlotSearch search, LocalDate date) {
    List<TimeSlot> candidates = candidates(search, date);
    if (candidates.isEmpty()) {
      return List.of();
    }
    return free(candidates, load(search, candidates));
  }

  /**
   * F5.4: up to {@code limit} bookable starts strictly after {@code after}, same local day first, then the following
   * days, up to the booking horizon (OQ-6, OQ-21, D4-5, D4-6). Walks day by day with {@link #day}'s computation:
   * at most 3 queries per open day. Stops at once if the dealership has no qualified technician or no bay of the
   * required type at all, since no later day can change that.
   */
  public List<TimeSlot> suggestions(SlotSearch search, Instant after, int limit) {
    List<TimeSlot> found = new ArrayList<>();
    LocalDate last = LocalDate.ofInstant(rules.horizon(), search.zone());
    for (LocalDate date = LocalDate.ofInstant(after, search.zone());
        !date.isAfter(last) && found.size() < limit; date = date.plusDays(1)) {
      List<TimeSlot> candidates = candidates(search, date).stream()
          .filter(s -> s.startAt().isAfter(after))
          .toList();
      if (candidates.isEmpty()) {
        continue;
      }
      DayLoad load = load(search, candidates);
      if (load.technicians().isEmpty() || load.bays().isEmpty()) {
        return List.of();
      }
      for (TimeSlot slot : free(candidates, load)) {
        if (found.size() == limit) {
          break;
        }
        found.add(slot);
      }
    }
    return found;
  }

  /** F4.4: grid, window and opening-hour rules applied to every 15-minute instant of the local day (no database). */
  List<TimeSlot> candidates(SlotSearch search, LocalDate date) {
    Instant from = date.atStartOfDay(search.zone()).toInstant();
    Instant to = date.plusDays(1).atStartOfDay(search.zone()).toInstant();
    Duration step = Duration.ofMinutes(SlotGrid.MINUTES);
    Duration length = Duration.ofMinutes(search.durationMinutes());
    List<TimeSlot> result = new ArrayList<>();
    for (Instant t = from; t.isBefore(to); t = t.plus(step)) {
      TimeSlot slot = new TimeSlot(t, t.plus(length), search.zone());
      if (SlotGrid.isOnGrid(slot.localStart())
          && rules.isWithinWindow(t)
          && BookingRules.fitsOneInterval(slot, search.openingIntervals())) {
        result.add(slot);
      }
    }
    return result;
  }

  /** F4.5: the range the candidates cover, loaded with one query per resource type. */
  private DayLoad load(SlotSearch search, List<TimeSlot> candidates) {
    Instant from = candidates.getFirst().startAt();
    Instant to = candidates.stream().map(TimeSlot::endAt).max(Instant::compareTo).orElseThrow();
    return loader.dayLoad(search, from, to);
  }

  /**
   * F4.6, the pure step (no database): a candidate is kept if some technician and some bay have no busy time
   * overlapping it, and the vehicle has none (BR-7, BR-8, BR-9; OQ-2 back-to-back allowed).
   */
  static List<TimeSlot> free(List<TimeSlot> candidates, DayLoad load) {
    Map<Long, List<BusyTime>> techs = byResource(load.technicians());
    Map<Long, List<BusyTime>> bayRows = byResource(load.bays());
    return candidates.stream()
        .filter(slot -> anyResourceFree(techs, slot)
            && anyResourceFree(bayRows, slot)
            && load.vehicle().stream().noneMatch(b -> busyDuring(b, slot)))
        .toList();
  }

  private static Map<Long, List<BusyTime>> byResource(List<BusyTime> rows) {
    Map<Long, List<BusyTime>> map = new LinkedHashMap<>();
    rows.forEach(r -> map.computeIfAbsent(r.resourceId(), id -> new ArrayList<>()).add(r));
    return map;
  }

  private static boolean anyResourceFree(Map<Long, List<BusyTime>> resources, TimeSlot slot) {
    return resources.values().stream().anyMatch(rows -> rows.stream().noneMatch(r -> busyDuring(r, slot)));
  }

  private static boolean busyDuring(BusyTime row, TimeSlot slot) {
    return !row.isFree() && slot.overlaps(row.startAt(), row.endAt());
  }
}
