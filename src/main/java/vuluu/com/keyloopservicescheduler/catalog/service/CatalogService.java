package vuluu.com.keyloopservicescheduler.catalog.service;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vuluu.com.keyloopservicescheduler.catalog.web.dto.DealershipResponse;
import vuluu.com.keyloopservicescheduler.catalog.web.dto.DealershipResponse.OpeningInterval;
import vuluu.com.keyloopservicescheduler.catalog.web.dto.DealershipResponse.ServiceDuration;
import vuluu.com.keyloopservicescheduler.catalog.web.dto.ServiceTypeResponse;
import vuluu.com.keyloopservicescheduler.domain.DealershipOpeningHours;
import vuluu.com.keyloopservicescheduler.domain.DealershipOpeningHoursRepository;
import vuluu.com.keyloopservicescheduler.domain.DealershipRepository;
import vuluu.com.keyloopservicescheduler.domain.DealershipServiceDuration;
import vuluu.com.keyloopservicescheduler.domain.DealershipServiceDurationRepository;
import vuluu.com.keyloopservicescheduler.domain.ServiceTypeRepository;
import vuluu.com.keyloopservicescheduler.domain.Skill;
import vuluu.com.keyloopservicescheduler.domain.SkillRepository;

/**
 * Reference data (T5.6, NICE): every dealership and every service type, ordered by id. A fixed number of queries per
 * call (one per table, no per-row lookups): lazy associations are read only by id, which Hibernate answers without
 * loading the row. The catalogue is small (OQ-23: ~500 dealerships), so there is no paging.
 */
@Service
@RequiredArgsConstructor
public class CatalogService {

  private static final Sort BY_ID = Sort.by("id");

  private final DealershipRepository dealerships;
  private final DealershipOpeningHoursRepository openingHours;
  private final DealershipServiceDurationRepository durations;
  private final ServiceTypeRepository serviceTypes;
  private final SkillRepository skills;

  /** Dealerships by id; opening intervals by day then opening time; overrides by service type id. */
  @Transactional(readOnly = true)
  public List<DealershipResponse> dealerships() {
    Map<Long, List<OpeningInterval>> hours = openingHours.findAll().stream()
        .sorted(Comparator.comparing(DealershipOpeningHours::getDayOfWeek)
            .thenComparing(DealershipOpeningHours::getOpens))
        .collect(Collectors.groupingBy(h -> h.getDealership().getId(), Collectors.mapping(
            h -> new OpeningInterval(h.getDayOfWeek().name(), h.getOpens(), h.getCloses()), Collectors.toList())));
    Map<Long, List<ServiceDuration>> overrides = durations.findAll().stream()
        .sorted(Comparator.comparing((DealershipServiceDuration d) -> d.getId().getServiceTypeId()))
        .collect(Collectors.groupingBy(d -> d.getId().getDealershipId(), Collectors.mapping(
            d -> new ServiceDuration(d.getId().getServiceTypeId(), d.getDurationMinutes()), Collectors.toList())));
    return dealerships.findAll(BY_ID).stream()
        .map(d -> new DealershipResponse(d.getId(), d.getName(), d.getTimeZone(),
            hours.getOrDefault(d.getId(), List.of()), overrides.getOrDefault(d.getId(), List.of())))
        .toList();
  }

  /** Service types by id, with the required skill as its code. */
  @Transactional(readOnly = true)
  public List<ServiceTypeResponse> serviceTypes() {
    Map<Long, String> skillCodes = skills.findAll().stream()
        .collect(Collectors.toMap(Skill::getId, Skill::getCode, (a, b) -> a));
    return serviceTypes.findAll(BY_ID).stream()
        .map(t -> new ServiceTypeResponse(t.getId(), t.getCode(), t.getName(), t.getDefaultDurationMinutes(),
            skillCodes.get(t.getRequiredSkill().getId()), t.getRequiredBayType().name()))
        .toList();
  }
}
