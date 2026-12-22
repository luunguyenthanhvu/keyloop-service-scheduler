# C4 level 3: Components of the Scheduler API

Package structure decided in P-8 (revised 2026-12-21) and guarded by `ArchitectureTest` (P-11). Base package `vuluu.com.keyloopservicescheduler`. Update this diagram in the same PR as any package or component change (rule b).

Status after Phase 4: `booking/web`, `booking/service`, `common/config`, `common/error` and `domain` hold the booking flow F1 ([flows/f1-create-booking.md](flows/f1-create-booking.md)) including the concurrency retry (F2 is drawn inside F1), cancel F3 ([flows/f3-cancel.md](flows/f3-cancel.md)), day availability F4 ([flows/f4-day-availability.md](flows/f4-day-availability.md)) and suggested start times F5 ([flows/f5-suggested-start-times.md](flows/f5-suggested-start-times.md)). The day listing lives in `booking`, not in a separate feature, because its engine (`SlotFinder`) is also used by the booking's 409 (D4-3). Database reads of the scheduling flows go through `SchedulingDataLoader`; `SlotFinder` only computes. `common/web/dto` holds response DTOs shared by a feature and `common/error` (`StartTimeResponse`, Phase 4 review). `common/observability` is still only a `package-info.java`. Each box names the phase that fills it.

Note: `booking/service` depends on `booking/web/dto` (the mapper builds response records), and `booking/web` depends on `booking/service`. The dependency between the two packages is therefore two-way at package level, but only through the DTO records, never the controllers.

```mermaid
C4Component
    title Components: Scheduler API (Spring Boot, one JVM)

    System_Ext(client, "Client mock", "OpenAPI spec + cURL examples")
    ContainerDb(db, "PostgreSQL 16", "Flyway schema; exclusion constraints guard against double booking (23P01)")

    Container_Boundary(api, "Scheduler API") {
        Component(web, "booking/web", "Spring MVC controllers + dto records", "AppointmentController (book, get, cancel), AvailabilityController (day listing, Phase 4); jakarta.validation; sees DTOs only, never entities (Phase 2)")
        Component(service, "booking/service", "Spring services", "BookingService (retry loop, Phase 3), BookingRules (Clock), AvailabilityChecker, CandidateOrdering, ExclusionViolationClassifier + ResourceClash (23P01/40P01, Phase 3), BookingAttemptListener test seam (no-op in production, Phase 3; cancel hook Phase 4), entity-DTO mappers (Phase 2); SchedulingDataLoader (all reads of the scheduling flows), SlotFinder (pure slot engine for the day listing and 409 suggestions), AvailabilityService, CancellationService (Phase 4)")
        Component(shareddto, "common/web/dto", "Java records", "Response DTOs shared by features and common/error: StartTimeResponse (Phase 4 review)")
        Component(domain, "domain", "JPA entities + Spring Data repositories", "Shared by every feature; ddl-auto=validate (Phase 1); lockById row locks on vehicle, technician, bay (Phase 3) and appointment (cancel, Phase 4); day busy-time queries (Phase 4)")
        Component(error, "common/error", "@RestControllerAdvice", "ErrorCode catalogue (code, Category, status, message), BusinessException (+ suggestedStartTimes, Phase 4), RFC 9457 ProblemDetail with code (Phase 2)")
        Component(config, "common/config", "Spring @Configuration", "Clock bean (Phase 2), TransactionConfig: read-only and READ COMMITTED TransactionTemplate beans (Phase 4 review)")
        Component(obs, "common/observability", "Servlet filter, Micrometer", "X-Request-Id, JSON logs, booking metrics (Phase 5)")
    }

    Rel(client, web, "POST/GET /api/v1/appointments, POST .../{id}/cancel, GET /api/v1/dealerships/{id}/availability", "HTTPS/JSON")
    Rel(web, service, "Calls with request DTOs, gets response DTOs")
    Rel(service, domain, "Loads and saves entities")
    Rel(domain, db, "SQL", "JDBC")
    Rel(web, error, "Exceptions rendered by")
    Rel(error, shareddto, "Types 409 suggestedStartTimes with")
    Rel(service, config, "Uses Clock from")

    UpdateLayoutConfig($c4ShapeInRow="3", $c4BoundaryInRow="1")
```

Dependency rules (checked by `ArchitectureTest`):
- `booking/web` must not depend on `domain`. The mappers between entities and DTOs therefore live in `booking/service`.
- `domain` must not depend on `booking`.
- `common` must not depend on `booking` (Phase 4 review): shared DTOs live in `common/web/dto`.

Not drawn: `common/observability` wraps every request as a filter (Phase 5), so its arrows are left out to keep the diagram readable.
