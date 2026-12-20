package vuluu.com.keyloopservicescheduler.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Comparator;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vuluu.com.keyloopservicescheduler.domain.DealershipRepository;
import vuluu.com.keyloopservicescheduler.domain.ServiceBayRepository;
import vuluu.com.keyloopservicescheduler.domain.ServiceTypeRepository;
import vuluu.com.keyloopservicescheduler.domain.Skill;
import vuluu.com.keyloopservicescheduler.domain.TechnicianRepository;
import vuluu.com.keyloopservicescheduler.domain.VehicleRepository;

/** Read-only reference data for clients and the demo (OQ-15). Data is seeded by migrations. */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Reference data")
@Transactional(readOnly = true)
public class ReferenceDataController {

  private final DealershipRepository dealerships;
  private final ServiceTypeRepository serviceTypes;
  private final VehicleRepository vehicles;
  private final TechnicianRepository technicians;
  private final ServiceBayRepository bays;

  public ReferenceDataController(DealershipRepository dealerships, ServiceTypeRepository serviceTypes,
      VehicleRepository vehicles, TechnicianRepository technicians, ServiceBayRepository bays) {
    this.dealerships = dealerships;
    this.serviceTypes = serviceTypes;
    this.vehicles = vehicles;
    this.technicians = technicians;
    this.bays = bays;
  }

  public record DealershipView(long id, String name, String timeZone, List<BayView> serviceBays,
      List<TechnicianView> technicians) {
  }

  public record BayView(long id, String name, String bayType) {
  }

  public record TechnicianView(long id, String name, List<String> skills) {
  }

  public record ServiceTypeView(long id, String code, String name, int durationMinutes,
      String requiredSkill, String requiredBayType) {
  }

  public record VehicleView(long id, String vin, String make, String model, Integer modelYear,
      long ownerCustomerId, String ownerName) {
  }

  @GetMapping("/dealerships")
  @Operation(summary = "List dealerships with their service bays and technicians")
  public List<DealershipView> dealerships() {
    return dealerships.findAll().stream()
        .sorted(Comparator.comparing(d -> d.getId()))
        .map(d -> new DealershipView(d.getId(), d.getName(), d.zoneId().getId(),
            bays.findByDealershipIdOrderById(d.getId()).stream()
                .map(b -> new BayView(b.getId(), b.getName(), b.getBayType().name())).toList(),
            technicians.findByDealershipIdOrderById(d.getId()).stream()
                .map(t -> new TechnicianView(t.getId(), t.getName(),
                    t.getSkills().stream().map(Skill::getCode).sorted().toList()))
                .toList()))
        .toList();
  }

  @GetMapping("/service-types")
  @Operation(summary = "List service types with duration, required skill and bay type")
  public List<ServiceTypeView> serviceTypes() {
    return serviceTypes.findAll().stream()
        .sorted(Comparator.comparing(s -> s.getId()))
        .map(s -> new ServiceTypeView(s.getId(), s.getCode(), s.getName(), s.getDurationMinutes(),
            s.getRequiredSkill().getCode(), s.getRequiredBayType().name()))
        .toList();
  }

  @GetMapping("/vehicles")
  @Operation(summary = "List vehicles and their owners")
  public List<VehicleView> vehicles() {
    return vehicles.findAll().stream()
        .sorted(Comparator.comparing(v -> v.getId()))
        .map(v -> new VehicleView(v.getId(), v.getVin(), v.getMake(), v.getModel(), v.getModelYear(),
            v.getOwner().getId(), v.getOwner().getName()))
        .toList();
  }
}
