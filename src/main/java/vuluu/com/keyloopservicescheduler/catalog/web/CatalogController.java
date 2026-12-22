package vuluu.com.keyloopservicescheduler.catalog.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vuluu.com.keyloopservicescheduler.catalog.service.CatalogService;
import vuluu.com.keyloopservicescheduler.catalog.web.dto.DealershipResponse;
import vuluu.com.keyloopservicescheduler.catalog.web.dto.ServiceTypeResponse;

/** Read-only reference data (T5.6, OQ-15): the ids a client needs to call the booking API. */
@Tag(name = "Reference data", description = "Dealerships and service types: the ids the booking API needs")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CatalogController {

  private final CatalogService catalogService;

  @Operation(summary = "List dealerships",
      description = "Ordered by id, with time zone, weekly opening hours (local time) and duration overrides.")
  @ApiResponse(responseCode = "200", description = "Every dealership",
      content = @Content(mediaType = "application/json",
          array = @ArraySchema(schema = @Schema(implementation = DealershipResponse.class)),
          examples = @ExampleObject(CatalogExamples.DEALERSHIPS)))
  @GetMapping("/dealerships")
  public List<DealershipResponse> dealerships() {
    return catalogService.dealerships();
  }

  @Operation(summary = "List service types",
      description = "Ordered by id, with default duration, required skill code and required bay type.")
  @ApiResponse(responseCode = "200", description = "Every service type",
      content = @Content(mediaType = "application/json",
          array = @ArraySchema(schema = @Schema(implementation = ServiceTypeResponse.class)),
          examples = @ExampleObject(CatalogExamples.SERVICE_TYPES)))
  @GetMapping("/service-types")
  public List<ServiceTypeResponse> serviceTypes() {
    return catalogService.serviceTypes();
  }
}
