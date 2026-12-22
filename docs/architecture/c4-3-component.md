# C4 level 3: Components of the Scheduler API

Package structure decided in P-8 (revised 2026-12-21) and guarded by `ArchitectureTest` (P-11). Base package `vuluu.com.keyloopservicescheduler`. Update this diagram in the same PR as any package or component change (rule b).

Status after Phase 7 (issue #10): no new package; `booking/web/TryItOutExamples` (a springdoc `OpenApiCustomizer`) gives Swagger UI a bookable example computed from the `Clock` (D7-1). Status after Phase 6 (issue #9): no new package. Technician shifts (T6.1) add `domain/TechnicianShift` + `TechnicianShiftRepository` (read by `SchedulingDataLoader.shifts`) and `booking/service/TechnicianShifts` (one predicate for the pre-check, the retry re-query, the listing and the suggestions). Idempotency-Key (T6.2) adds `domain/IdempotencyKey` + repository, `booking/service/RequestHash`, `BookingResult`, `IdempotencyKeyConflict` (23505 on `idempotency_key_pk`, kept apart from `ExclusionViolationClassifier`), and `booking/web/IdempotencyKeyHeader` (format check, header names). Status after Phase 5: observability is in place (`common/observability/RequestIdFilter`, `booking/service/BookingTelemetry`), the OpenAPI metadata is in `common/config/OpenApiConfig` with the documentation-only `common/error/ApiProblem` schema, and a second feature `catalog` serves read-only reference data (T5.6). Status after Phase 4: `booking/web`, `booking/service`, `common/config`, `common/error` and `domain` hold the booking flow F1 ([flows/f1-create-booking.md](flows/f1-create-booking.md)) including the concurrency retry (F2 is drawn inside F1), cancel F3 ([flows/f3-cancel.md](flows/f3-cancel.md)), day availability F4 ([flows/f4-day-availability.md](flows/f4-day-availability.md)) and suggested start times F5 ([flows/f5-suggested-start-times.md](flows/f5-suggested-start-times.md)). The day listing lives in `booking`, not in a separate feature, because its engine (`SlotFinder`) is also used by the booking's 409 (D4-3). Database reads of the scheduling flows go through `SchedulingDataLoader`; `SlotFinder` only computes. `common/web/dto` holds response DTOs shared by a feature and `common/error` (`StartTimeResponse`, Phase 4 review). Each box names the phase that fills it.

Note: `booking/service` depends on `booking/web/dto` (the mapper builds response records), and `booking/web` depends on `booking/service`. The dependency between the two packages is therefore two-way at package level, but only through the DTO records, never the controllers.

```mermaid
C4Component
    title Components: Scheduler API (Spring Boot, one JVM)

    System_Ext(client, "Client mock", "OpenAPI spec + cURL examples")
    ContainerDb(db, "PostgreSQL 16", "Flyway schema; exclusion constraints guard against double booking (23P01)")

    Container_Boundary(api, "Scheduler API") {
        Component(web, "booking/web", "Spring MVC controllers + dto records", "AppointmentController (book, get, cancel), AvailabilityController (day listing, Phase 4); jakarta.validation; sees DTOs only, never entities (Phase 2); OpenAPI annotations + ApiExamples (Phase 5); IdempotencyKeyHeader: Idempotency-Key format, Idempotent-Replayed (Phase 6); TryItOutExamples: Swagger UI 'Try it out' values from the Clock (Phase 7, D7-1)")
        Component(service, "booking/service", "Spring services", "BookingService (retry loop, Phase 3), BookingRules (Clock), AvailabilityChecker, CandidateOrdering, ExclusionViolationClassifier + ResourceClash (23P01/40P01, Phase 3), BookingAttemptListener test seam (no-op in production, Phase 3; cancel hook Phase 4), entity-DTO mappers (Phase 2); SchedulingDataLoader (all reads of the scheduling flows), SlotFinder (pure slot engine for the day listing and 409 suggestions), AvailabilityService, CancellationService (Phase 4); BookingTelemetry: booking and cancel log lines, booking.outcome / booking.duration / booking.conflict (Phase 5); TechnicianShifts, RequestHash, BookingResult, IdempotencyKeyConflict (Phase 6)")
        Component(catalog, "catalog/web + catalog/service", "Spring MVC + Spring service", "CatalogController: GET /api/v1/dealerships, /api/v1/service-types; CatalogService reads the domain, maps to catalog/web/dto records (T5.6, Phase 5)")
        Component(shareddto, "common/web/dto", "Java records", "Response DTOs shared by features and common/error: StartTimeResponse (Phase 4 review)")
        Component(domain, "domain", "JPA entities + Spring Data repositories", "Shared by every feature; ddl-auto=validate (Phase 1); lockById row locks on vehicle, technician, bay (Phase 3) and appointment (cancel, Phase 4); day busy-time queries (Phase 4); TechnicianShift, IdempotencyKey (Phase 6)")
        Component(error, "common/error", "@RestControllerAdvice", "ErrorCode catalogue (code, Category, status, message), BusinessException (+ suggestedStartTimes, Phase 4), RFC 9457 ProblemDetail with code (Phase 2) and requestId; ErrorCode.forUnexpected: 503 SERVICE_UNAVAILABLE for temporary DB failures, else 500 (Phase 5 review); ApiProblem: documentation-only schema of that body (Phase 5)")
        Component(config, "common/config", "Spring @Configuration", "Clock bean (Phase 2), TransactionConfig: read-only and READ COMMITTED TransactionTemplate beans (Phase 4 review), OpenApiConfig: spec metadata and templated server (Phase 5)")
        Component(obs, "common/observability", "Servlet filter", "RequestIdFilter: validated X-Request-Id, MDC requestId, echoed header; ordered first (Phase 5). Generic: never depends on a feature")
    }

    Rel(client, obs, "Every request passes the filter first", "HTTPS/JSON")
    Rel(obs, web, "POST/GET /api/v1/appointments, POST .../{id}/cancel, GET /api/v1/dealerships/{id}/availability")
    Rel(obs, catalog, "GET /api/v1/dealerships, /api/v1/service-types")
    Rel(catalog, domain, "Reads entities")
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
- `common` must not depend on `booking` or `catalog` (Phase 4 review, widened in Phase 5): shared DTOs live in `common/web/dto`.
- Every `web` package (booking, catalog, common) must not depend on `domain` (widened in Phase 5 from `booking/web`).
- `catalog` must not depend on `booking` (Phase 5): features are independent.

Observability (Phase 5): `RequestIdFilter` is generic and lives in `common/observability`; the booking-specific log lines and meters live in `booking/service/BookingTelemetry`, because `common` must not depend on a feature (D5-3). JSON logs are configuration only (`application-json.properties`, ECS, P-6), so they have no box. Actuator `/health` (no details), `/info` (build info) and `/prometheus` are in [c4-2-container.md](c4-2-container.md).
