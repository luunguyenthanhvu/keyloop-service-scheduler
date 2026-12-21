# C4 level 3: Components of the Scheduler API

Package structure decided in P-8 (revised 2026-12-21) and guarded by `ArchitectureTest` (P-11). Base package `vuluu.com.keyloopservicescheduler`. Update this diagram in the same PR as any package or component change (rule b).

Status at the end of the Phase 2 refactor step: only `domain` holds classes; the other packages exist as `package-info.java`. Each box names the phase that fills it.

```mermaid
C4Component
    title Components: Scheduler API (Spring Boot, one JVM)

    System_Ext(client, "Client mock", "OpenAPI spec + cURL examples")
    ContainerDb(db, "PostgreSQL 16", "Flyway schema; exclusion constraints guard against double booking")

    Container_Boundary(api, "Scheduler API") {
        Component(web, "booking/web", "Spring MVC controllers + dto records", "HTTP in/out, jakarta.validation; sees DTOs only, never entities (Phase 2)")
        Component(service, "booking/service", "Spring services", "BookingService, BookingRules (Clock), AvailabilityChecker, CandidateOrdering, entity-DTO mappers (Phase 2; retry in Phase 3)")
        Component(domain, "domain", "JPA entities + Spring Data repositories", "Shared by every feature; ddl-auto=validate (Phase 1)")
        Component(error, "common/error", "@RestControllerAdvice", "ErrorCode enum, business exceptions, RFC 9457 ProblemDetail with code (Phase 2)")
        Component(config, "common/config", "Spring @Configuration", "Clock bean and other shared config (Phase 2)")
        Component(obs, "common/observability", "Servlet filter, Micrometer", "X-Request-Id, JSON logs, booking metrics (Phase 5)")
    }

    Rel(client, web, "POST/GET /api/v1/appointments", "HTTPS/JSON")
    Rel(web, service, "Calls with request DTOs, gets response DTOs")
    Rel(service, domain, "Loads and saves entities")
    Rel(domain, db, "SQL", "JDBC")
    Rel(web, error, "Exceptions rendered by")
    Rel(service, config, "Uses Clock from")

    UpdateLayoutConfig($c4ShapeInRow="3", $c4BoundaryInRow="1")
```

Dependency rules (checked by `ArchitectureTest`):
- `booking/web` must not depend on `domain`. The mappers between entities and DTOs therefore live in `booking/service`.
- `domain` must not depend on `booking`.

Not drawn: `common/observability` wraps every request as a filter (Phase 5), so its arrows are left out to keep the diagram readable.
