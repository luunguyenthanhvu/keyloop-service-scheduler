package vuluu.com.keyloopservicescheduler;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Package conventions (P-8 revised, P-11). Production classes only; tests may cross layers.
 *
 * <p>{@code allowEmptyShould(true)}: {@code booking.web} has no classes until Phase 2 adds the controller, and the rule
 * must already hold (and not fail as "empty") at that point.
 */
@AnalyzeClasses(packages = "vuluu.com.keyloopservicescheduler", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

  /** Entities and repositories never reach the HTTP layer; the mappers live in booking.service (P-8 revised). */
  @ArchTest
  static final ArchRule webDoesNotSeeTheDomain = noClasses()
      .that().resideInAPackage("..booking.web..")
      .should().dependOnClassesThat().resideInAPackage("..domain..")
      .allowEmptyShould(true)
      .because("entities never leave the service layer; booking.web sees only DTO records");

  /** The domain model does not know about the use cases built on it. */
  @ArchTest
  static final ArchRule domainDoesNotSeeBooking = noClasses()
      .that().resideInAPackage("..domain..")
      .should().dependOnClassesThat().resideInAPackage("..booking..")
      .because("dependencies point from booking to domain, never back");
}
