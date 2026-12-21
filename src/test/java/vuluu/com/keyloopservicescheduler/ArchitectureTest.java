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

  /** Entities and repositories never reach the HTTP layer; the mappers live in booking.service (P-8 revised). */
  @ArchTest
  static final ArchRule webDoesNotSeeTheDomain = noClasses()
      .that().resideInAPackage("..booking.web..")
      .should().dependOnClassesThat().resideInAPackage("..domain..")
      .because("entities never leave the service layer; booking.web sees only DTO records");

  /** The domain model does not know about the use cases built on it. */
  @ArchTest
  static final ArchRule domainDoesNotSeeBooking = noClasses()
      .that().resideInAPackage("..domain..")
      .should().dependOnClassesThat().resideInAPackage("..booking..")
      .because("dependencies point from booking to domain, never back");

  /** Error responses are built in one place from the ErrorCode catalogue (P-9, OQ-22). */
  @ArchTest
  static final ArchRule problemDetailOnlyInCommonError = noClasses()
      .that().resideOutsideOfPackage("..common.error..")
      .should().dependOnClassesThat().areAssignableTo(ProblemDetail.class)
      .because("every error response is rendered by common.error.ApiExceptionHandler from ErrorCode");
}
