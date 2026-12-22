package vuluu.com.keyloopservicescheduler;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.http.ProblemDetail;

/**
 * Package conventions (P-8 revised, P-11). Production classes only; tests may cross layers. Every rule fails if its
 * package is empty, so renaming a package cannot make a rule pass silently.
 */
@AnalyzeClasses(packages = "vuluu.com.keyloopservicescheduler", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

  /**
   * Entities and repositories never reach an HTTP layer; the mappers live in each feature's service package (P-8
   * revised). Widened in Phase 5 from booking.web to every web package (booking.web, catalog.web, common.web).
   */
  @ArchTest
  static final ArchRule webDoesNotSeeTheDomain = noClasses()
      .that().resideInAPackage("..web..")
      .should().dependOnClassesThat().resideInAPackage("..domain..")
      .because("entities never leave the service layer; web packages see only DTO records");

  /** The domain model does not know about the use cases built on it. */
  @ArchTest
  static final ArchRule domainDoesNotSeeBooking = noClasses()
      .that().resideInAPackage("..domain..")
      .should().dependOnClassesThat().resideInAPackage("..booking..")
      .because("dependencies point from booking to domain, never back");

  /**
   * Shared code never depends on a feature (Phase 4 review): common/error types the 409 suggestions with the shared
   * DTO in common/web/dto, not with booking's records.
   */
  @ArchTest
  static final ArchRule commonDoesNotSeeFeatures = noClasses()
      .that().resideInAPackage("..common..")
      .should().dependOnClassesThat().resideInAnyPackage("..booking..", "..catalog..")
      .because("common is shared by every feature (booking, catalog since Phase 5), so dependencies point into common"
          + " only");

  /** The reference data feature (T5.6) reads the domain itself; it never reuses booking's services or DTOs. */
  @ArchTest
  static final ArchRule catalogDoesNotSeeBooking = noClasses()
      .that().resideInAPackage("..catalog..")
      .should().dependOnClassesThat().resideInAPackage("..booking..")
      .because("features are independent; shared code belongs in common");

  /** Error responses are built in one place from the ErrorCode catalogue (P-9, OQ-22). */
  @ArchTest
  static final ArchRule problemDetailOnlyInCommonError = noClasses()
      .that().resideOutsideOfPackage("..common.error..")
      .should().dependOnClassesThat().areAssignableTo(ProblemDetail.class)
      .because("every error response is rendered by common.error.ApiExceptionHandler from ErrorCode");
}
