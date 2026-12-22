# Keyloop Service Scheduler

Take-home technical assessment for Keyloop, **Scenario A: Unified Service Scheduler**, **backend layer only**. A REST API lets a user request a service appointment for a vehicle, service type and dealership at a desired time. Before confirming, it checks that a service bay and a qualified technician are both free for the whole service duration. On success it persists an Appointment linking customer, vehicle, technician and bay. The client is mocked with an OpenAPI spec and cURL examples. Evaluation weighs design, code quality and tests, and **how the AI was directed and verified** as much as the code. Deadline: **Wed 23 Dec 2026, 22:00 (UTC+7)**.

## Docs (read before working)
- [docs/challenge/brief.md](docs/challenge/brief.md): the brief, verbatim (source PDF next to it)
- [docs/requirements.md](docs/requirements.md): requirement IDs (REQ-x.y), acceptance criteria, deliverables checklist
- [docs/domain.md](docs/domain.md): domain glossary, brief vs general knowledge
- [docs/open-questions.md](docs/open-questions.md): ambiguities, options, recommendations, decision status
- [docs/plan.md](docs/plan.md): phased implementation plan and tasks (APPROVED 2026-12-21; one GitHub issue per phase, #2 to #10)
- [docs/assumptions.md](docs/assumptions.md): assumptions with reasons (G1-G3 and OQ summaries), source for the README
- [docs/ai-log.md](docs/ai-log.md): log of AI work sessions
- [docs/system-design.md](docs/system-design.md): the System Design Document (Part 1 of the brief, T7.1); [README.md](README.md): build/run/test, API, tests, AI Collaboration Narrative (T7.2)
- [docs/manual-testing.md](docs/manual-testing.md): Swagger UI walkthrough and the Postman collection in `docs/postman/`
- [docs/architecture/](docs/architecture/): data model (ERD + key constraints), C4 context, container and component diagrams, flow diagrams in `flows/` (F1 with F2 inside it, F3, F4, F5 done). **Read before writing code.**

## Roles
- **User = tech lead.** Decides scope, design, schema and trade-offs. Approves every decision.
- **Claude = engineer.** Proposes options, argues trade-offs (including disagreeing with the lead), implements, and verifies.

## Collaboration rules
- **Evidence or it didn't happen.** Never claim something works without a passing test or command output shown in the session.
- **Never silently change an agreed decision or the database schema.** Propose the change, explain why, wait for approval. Schema changes go through a new migration, never an edit to an applied one.
- **One decision at a time.** Small, reviewable steps. Every behaviour change comes with tests. Reference REQ and OQ IDs in tests and commits.
- **Keep it simple.** No microservices, message brokers or authentication unless the lead asks.
- **State every assumption explicitly.** If it is not in the brief, it is an open question or a documented assumption, not a requirement.
- **Log each session.** After each work session, append an entry to `docs/ai-log.md`.
- **Stay inside the repository.** Do not read or write files outside this repository without the tech lead's permission (P-10).
- **Never commit or push.** Hand over the changed files, a per-file changelog and a suggested commit message with REQ/OQ IDs. The tech lead reviews, runs `./mvnw verify` and commits.

## Architecture docs rules
- **(a) Read first.** Before writing code, read `docs/architecture/` (data model, C4 diagrams, existing flow diagrams).
- **(b) Same PR.** A PR that changes structure (tables, keys, constraints, containers, packages) or a flow must update the affected diagram in the same PR.
- **(c) Flows F1..F5.** Each flow gets a Mermaid `sequenceDiagram` with numbered steps `Fx.y`, drawn in the phase that implements the flow. Each flow has exactly one test `FxFlowIT` (MockMvc + Testcontainers) that asserts step by step, naming the `Fx.y` step in each assertion. **Exception (amended 2026-12-22):** F2 "Lost race and retry" is drawn inside F1 as F1.8a-F1.8f, and `BookingConcurrencyIT` is its flow test (no `F2FlowIT`).

## Current repo state (facts, not decisions)
- Java 21, Maven wrapper (executable), **Spring Boot 4.2.1** parent, Lombok, `spring-boot-docker-compose`; devtools removed (P-1).
- Phase 0 dependencies in place: webmvc, validation, data-jpa, flyway (+ PostgreSQL module), PostgreSQL driver, actuator, Prometheus registry, springdoc 3.3.0; tests: Testcontainers 2 PostgreSQL.
- `compose.yaml`: `postgres` (`postgres:16-alpine`, db/user/password `scheduler`), `app` (built from `Dockerfile`, profile `demo`, port 8080) and `test` (compose profile `test`, runs `./mvnw verify`; mounts `docs/api` read-only for `OpenApiSpecIT`, D6-11). Run: `docker compose up --build`; reset: `docker compose down -v`; tests: `docker compose run --rm test`.
- Flyway: schema `db/migration/V1__schema.sql`, `V2__technician_shift.sql`, `V3__idempotency_key.sql` (Phase 6); demo data `db/seed/V100__demo_data.sql`, `V101__demo_shifts.sql`, loaded only with the `demo` profile (`application-demo.properties`). A database that already ran V100 fails validation on V2/V3 (no `outOfOrder`): run `docker compose down -v` first. JPA entities and repositories in `domain` (`ddl-auto=validate`).
- Test dependency ArchUnit 1.5.1 (P-11).
- Phase 2 API: `POST /api/v1/appointments`, `GET /api/v1/appointments/{id}`. `spring.jackson.deserialization.fail-on-unknown-properties=true`.
- Phase 3 concurrency: `BookingService.insertWithRetry` makes up to 10 insert attempts; after a clash the replacement is a random free id (`CandidateOrdering.replacement`, D3-4). The read-back runs outside the retry. `ExclusionViolationClassifier` maps 23P01 + constraint name / 40P01 from `PSQLException` to `ResourceClash` (PostgreSQL driver is compile scope for this). Row locks `lockById` (PESSIMISTIC_WRITE) on Vehicle/Technician/ServiceBay repositories. Test seam `BookingAttemptListener` (`NoOpBookingAttemptListener` in production; tests use `RecordingAttemptListener` via `AttemptListenerTestConfig`, imported by `AbstractApiIT`). Race tests in `BookingConcurrencyIT`.
- Phase 4 API: `POST /api/v1/appointments/{id}/cancel` (`CancellationService`: row lock `AppointmentRepository.lockById`, 404 -> 409 `APPOINTMENT_ALREADY_CANCELLED` -> 422 `APPOINTMENT_ALREADY_STARTED`, 200 `AppointmentResponse` with `cancelledAt`); `GET /api/v1/dealerships/{id}/availability?serviceTypeId=&date=[&vehicleId=]` (`AvailabilityController` in `booking/web`, `AvailabilityService`). `SchedulingDataLoader` does every read (search inputs with 404s, duration and opening hours also for `BookingService`, one busy-time query per resource type per day). One slot engine `SlotFinder` (candidates from `SlotGrid` + `BookingRules.isWithinWindow` + `BookingRules.fitsOneInterval`, overlap in memory with `TimeSlot.overlaps`) feeds the listing and `suggestedStartTimes` (<= 3) on every 409 NOT_BOOKABLE (`BookingService.book` wraps them in one place, fresh read-only transaction). New response shapes use local times with offset (`OffsetDateTime`, D4-7); `StartTimeResponse` lives in `common/web/dto` and types `BusinessException.suggestedStartTimes`. `AppointmentResponse` keeps `LocalDateTime` + `timeZone`; `cancelledAt` is `null` while CONFIRMED (key always present). Test seam `BookingAttemptListener.afterCancelLock` (delay in `RecordingAttemptListener.cancelDelay`). API tests use `TestClock` (fixed at 2027-01-04T00:00Z, reset before each test, `clock.set(...)` to move it) and Hibernate statistics (`statementsFor`) to count SQL.
- Phase 5 observability: `common/observability/RequestIdFilter` (first filter; `X-Request-Id` kept only if it matches `[A-Za-z0-9-]{1,64}`, else a new UUID; MDC key `requestId`, removed in `finally`; echoed header) and `requestId` on every ProblemDetail. `booking/service/BookingTelemetry`: one INFO line per booking outcome, per conflict (lost race) and per cancel outcome (ids only, readable message + SLF4J key-values); meters `booking.outcome{result,reason}`, `booking.duration{result}` (percentile histogram), `booking.conflict{resource}`, recorded once per `BookingService.book` call in its `finally`. JSON logs: profile `json` (`application-json.properties`, ECS); the compose `app` service runs `demo,json`. Actuator: health `show-details=never`, info = build-info goal + `info.app.name`.
- Phase 5 API polish: OpenAPI metadata `common/config/OpenApiConfig` (server `{baseUrl}`, default `http://localhost:8080`; keys sorted); controllers carry `@Tag`/`@Operation`/`@ApiResponse` with real examples (`booking/web/ApiExamples`, `catalog/web/CatalogExamples`); error schema `common/error/ApiProblem` (documentation only). `docs/api/openapi.yaml` is generated and checked by `OpenApiSpecIT` (regenerate with `-Dopenapi.write=true`; the Docker-only command is in its javadoc); `docs/curl-examples.md` holds every endpoint and status with real responses. Reference data (T5.6): `catalog/web` + `catalog/service`, `GET /api/v1/dealerships`, `GET /api/v1/service-types`. `AbstractApiIT` registers the production `RequestIdFilter` on MockMvc.
- Phase 6 technician shifts (T6.1): table `technician_shift` (V2; EXCLUDE `technician_shift_no_overlap`, grid/order/day CHECKs); entity `domain/TechnicianShift`, `TechnicianShiftRepository.findShiftTimes` (projection `ShiftTime`). `SchedulingDataLoader.shifts(dealershipId)` -> `booking/service/TechnicianShifts` (no rows = opening hours; with rows, a day without a row is off; `allows` reuses `BookingRules.fitsOneInterval`). One predicate in the pre-check (F1.6), the retry re-query (F1.8c, shifts reused from `Prepared`), the listing and the suggestions (`SlotFinder.free(candidates, load, shifts)`); the shift query runs only when there is a candidate (listing: once per day with candidates; suggestions: once per walk). Demo S7: Alice (London EV technician) works Mon-Fri 08:00-13:00.
- Phase 6 Idempotency-Key (T6.2): optional header on `POST /api/v1/appointments`, format `[A-Za-z0-9-]{1,64}` checked in `booking/web/IdempotencyKeyHeader` (400 INVALID_REQUEST, key not echoed). Table `idempotency_key` (V3: `key` PK `idempotency_key_pk`, `request_hash` = SHA-256 of `vehicleId|serviceTypeId|dealershipId|startTime instant` (`RequestHash`), `appointment_id` nullable, `created_at`; no TTL). F1.2a lookup -> replay (201, same Location, `Idempotent-Replayed: true`, appointment as it is now) or 422 `IDEMPOTENCY_KEY_REUSED`. In the insert attempt the key row is the FIRST write, then the D3-3 locks, the appointment, then `appointment_id` is set, all one transaction; a 23505 on `idempotency_key_pk` (`IdempotencyKeyConflict`) -> F1.8g replay/422, not retried, not a `booking.conflict`. A keyed request that ends NOT_BOOKABLE reads its key once more before the 409 (F5.2a, D6-12). Only 201s store a key. `BookingService.book(request, key)` returns `BookingResult`; test seam `BookingAttemptListener.afterIdempotencyKeyInsert`. Races in `IdempotencyConcurrencyIT`.
- Phase 6 scope: T6.3 (create customer/vehicle) cut by the tech lead; it and the VIN-in-log fix are listed under "Future extensions" in `docs/assumptions.md` (source for the design doc).
- Phase 7 (issue #10): branch `docs/p7-submission`, created from `feat/p6-nice-to-have` (`9028fba`) while PR #18 was open, fast-forwarded to `main` (`c2e46e3`, PR #18 merged) before the commit. Docs plus D7-1: `README.md`, `docs/system-design.md`, `docs/manual-testing.md`, `docs/postman/keyloop-service-scheduler.postman_collection.json` (40 requests, 110 assertions; next Tuesday computed; ids captured from responses; a new Idempotency-Key per run; a cleanup folder cancels what the run booked, so it can be re-run without `down -v`; Newman: `postman/newman:6-alpine`). The README's AI Collaboration Narrative was drafted by the AI from `docs/ai-log.md` at the tech lead's request (plan T7.2 said "written by the tech lead"); pending the tech lead's review. `HELP.md` (Spring Initializr leftover) was never in the repository (`.gitignore` line 1); only the local copy was deleted.
- Tests: unit tests `*Test` run by surefire; `*IT` (API tests, `FxFlowIT`) run by failsafe (declared in `pom.xml`, configured by the Boot parent). Both run in `./mvnw verify`.
- Base package: `vuluu.com.keyloopservicescheduler`.

## Agreed decisions
<!-- Filled only after the tech lead decides. Format: - [OQ-n] decision (yyyy-mm-dd) -->
- [OQ-1] UTC `timestamptz`; dealership IANA zone; ISO-8601 with offset in; UTC + local out (2026-12-21)
- [OQ-2] Half-open `[start, end)`; back-to-back allowed; slot-table model rejected (2026-12-21)
- [OQ-3] Weekly opening hours per dealership, several intervals per day; appointment fits one interval; no holidays (2026-12-21)
- [OQ-4] Default duration per service type + per-dealership override; server computes and snapshots `end_at`; client duration/endTime -> 400 (2026-12-21)
- [OQ-5] 15-minute grid in local time; `SlotGrid.MINUTES` code constant shared with DB CHECKs; off-grid -> 400 (2026-12-21)
- [OQ-6] Exact time; 409 lists all reasons incl. `SLOT_TAKEN_CONCURRENTLY`; SHOULD `suggestedStartTimes`; natural + forced race tests (2026-12-21)
- [OQ-7] SHOULD: day listing `GET /api/v1/dealerships/{id}/availability?serviceTypeId&date`; every listed slot must be bookable (2026-12-21)
- [OQ-8] System assigns by id via `CandidateOrdering`; named constraints; retry only on 23P01 with our names (2026-12-21). Amended 2026-12-22: D3-1 fresh re-query of the clashing resource type; D3-2 40P01 deadlock retried with the same ids; D3-4 the first choice stays lowest id, a replacement is a random free id
- [OQ-9] One required skill per service type; technicians have skill sets; `skill.code` UNIQUE (2026-12-21)
- [OQ-10] Bay type must equal the service type's required bay type (2026-12-21)
- [OQ-11] PROVISIONAL: technicians available during opening hours; shifts are NICE-TO-HAVE (2026-12-21). Amended 2026-12-22 (Phase 6, D6-1..D6-3): weekly technician shifts implemented; a technician without shift rows keeps the opening hours
- [OQ-12] Bays/technicians belong to one dealership; one of each per appointment (2026-12-21)
- [OQ-13] Seeded customers/vehicles (MUST); create endpoints NICE; VIN UNIQUE, 17 chars, no I/O/Q (2026-12-21). Create endpoints (T6.3) cut 2026-12-22: future extension
- [OQ-14] Request has `vehicleId` only; customer = vehicle owner, snapshotted; no auth (2026-12-21)
- [OQ-15] `db/migration` schema, `db/seed` demo data (run profile only); tests create own data (2026-12-21)
- [OQ-16] `POST` -> 201 + Location; `GET` by id; statuses CONFIRMED/CANCELLED (2026-12-21)
- [OQ-17] DB enforcement only: EXCLUDE gist on tstzrange WHERE CONFIRMED; one READ COMMITTED tx per attempt; max 3 attempts (2026-12-21). Amended 2026-12-22 (D3-3): row locks on vehicle, technician, bay (that order) before the insert, contention only, not the guard; (D3-4) max 10 attempts instead of 3
- [OQ-18] Idempotency-Key NICE-TO-HAVE (2026-12-21). Implemented 2026-12-22 (Phase 6, D6-4..D6-6)
- [OQ-19] Cancel MUST; twice -> 409; started -> 422; no rescheduling (2026-12-21)
- [OQ-20] `appointment_vehicle_no_overlap`; 409 `VEHICLE_ALREADY_BOOKED` + `conflictingAppointmentId`; no retry (2026-12-21)
- [OQ-21] Past or > 90 days ahead -> 422; injected `Clock` (2026-12-21)
- [OQ-22] RFC 9457 ProblemDetail with `code`; 400/404/409/422 (2026-12-21)
- [OQ-23] Assumed scale stated in design doc; no load test (2026-12-21)
- [OQ-24] JSON logs; validated `X-Request-Id`; actuator health/info/prometheus; booking outcome/duration/retry metrics (2026-12-21)
- [OQ-25] PostgreSQL 16 (compose) + Testcontainers same image; Flyway; no H2 (2026-12-21)
- [OQ-26] Spring Boot latest stable 4.x (not 4.0); 45-minute dependency spike first (2026-12-21)

## Agreed implementation choices (plan section 6)
- [P-1] Keep Lombok on entities; no `@Data` on entities; remove devtools (2026-12-21). Revised: DTOs are Java records (2026-12-21, Phase 2). Revised 2026-12-22 (Phase 4 review, R4-4): Spring beans use Lombok `@RequiredArgsConstructor` instead of hand-written constructors; the transaction templates are beans in `common/config/TransactionConfig`, injected with `@Qualifier` (copied to the constructor by `lombok.config`)
- [P-2] JPQL overlap `startAt < :end AND endAt > :start`; native SQL only when JPQL cannot express it, reason written next to it (2026-12-21)
- [P-3] `BookingAttemptListener` test seam, no-op in production (2026-12-21)
- [P-4] Natural race test with ~100 ms pre-insert delay, test-only via P-3 (2026-12-21)
- [P-5] REJECTED: no `TEST_DB_URL`; Testcontainers only (2026-12-21)
- [P-6] JSON logs under `json` profile; on in Docker (2026-12-21)
- [P-7] Docker-only: `docker compose up --build` runs app (profile `demo`) + postgres; `docker compose down -v` after each run; `docker compose run --rm test` runs `./mvnw verify`; local JDK optional (revised 2026-12-21)
- [P-8] REVISED: hybrid package-by-feature, see "Package structure" below; was `api`, `booking`, `domain`, `observability`, `config` (2026-12-21, Phase 2)
- [P-9] One error-code enum incl. 409 reasons from OQ-6/OQ-20 (2026-12-21)
- [P-10] Stay inside the repo; AI never commits or pushes (2026-12-21)
- [P-11] ArchUnit `ArchitectureTest` (test scope) guards the package rules (2026-12-21, Phase 2)
- [F2] Drawn inside F1 as F1.8a-F1.8f; `BookingConcurrencyIT` is its flow test (2026-12-22, Phase 4 step 0, option a)
- [D4-1] Cancel: `PESSIMISTIC_WRITE` row lock in one READ COMMITTED tx; checks 404 -> already cancelled 409 -> started 422; cancelled-and-started -> 409 (2026-12-22)
- [D4-2] Cancel returns 200 `AppointmentResponse` (status CANCELLED, `cancelledAt`) (2026-12-22)
- [D4-3] One slot engine `SlotFinder` in `booking/service` for the listing and suggestions; reuses `BookingRules`; controller in `booking/web` (2026-12-22)
- [D4-4] Listing: unknown refs 404; bad params 400; past/beyond horizon/closed -> 200 []; response `date`, `timeZone`, `durationMinutes`, `startTimes` (2026-12-22)
- [D4-5] Every NOT_BOOKABLE 409 carries `suggestedStartTimes` (with the request's vehicle; `[]` if none); 400/404/422 none; race path computed after the loop in a fresh read-only tx (2026-12-22)
- [D4-6] Suggestions walk day by day, stop at 3 or the horizon; worst case 3 x 91 queries; stop early when no qualified technician or bay exists (2026-12-22)
- [D4-7] New response shapes (listing, suggestions) carry `localStartTime`/`localEndTime` as `OffsetDateTime`; `AppointmentResponse` unchanged (2026-12-22)
- [R4-1] Phase 4 review: `SchedulingDataLoader` holds every read of the scheduling flows, `SlotFinder` only computes; `BookingService` uses the loader for duration and opening hours (2026-12-22)
- [R4-2] Phase 4 review: `cancelledAt` stays `null` (key present) while CONFIRMED (2026-12-22)
- [R4-3] Phase 4 review: `suggestedStartTimes` typed with the shared DTO `common/web/dto/StartTimeResponse`; ArchUnit rule `common` must not depend on `booking` (2026-12-22)
- [R4-4] Phase 4 review: `@RequiredArgsConstructor` on Spring beans (services, components, controllers); `TransactionConfig` beans `readOnlyTx` / `readCommittedTx` with the same settings as before (2026-12-22)
- [D5-1] Request id: `OncePerRequestFilter` in `common/observability`, ordered first; MDC `requestId` removed in `finally`; generated id is a UUID; RFC 9457 bodies carry `requestId` (2026-12-22)
- [D5-2] JSON logs: Spring Boot structured logging, ECS, only in `application-json.properties`; no extra dependency (2026-12-22)
- [D5-3] One INFO line per booking outcome, per conflict and per cancel outcome; ids only, no VIN/name/email/phone; written by `booking/service/BookingTelemetry`, not by `BookingAttemptListener` (2026-12-22)
- [D5-4] `booking.outcome{result,reason}`: one increment per `BookingService.book` call; result confirmed/not_bookable/rejected/error; reason `none`, the 409 reasons joined with `+` (8 values), the error code (5 values), or INTERNAL_ERROR / SERVICE_UNAVAILABLE (D5-11); Spring MVC 400s are not counted (2026-12-22). Changed 2026-12-22 (Phase 6, D6-6): result gains `replayed` (reason `none`); rejected gains `IDEMPOTENCY_KEY_REUSED`; a malformed Idempotency-Key 400 is not counted
- [D5-5] `booking.duration{result}` timer around the whole `book()` call incl. suggestions, percentile histogram; `booking.conflict{resource}` (renamed from `booking.retry` by the tech lead) counts every conflict, retried or not; no meters for cancel/availability (2026-12-22)
- [D5-6] Actuator health shows no details; info shows build info and the app name (2026-12-22)
- [D5-7] `docs/api/openapi.yaml` is for API consumers and kept equal to the code by `OpenApiSpecIT`; deterministic; server `{baseUrl}` instead of a hard-coded localhost (2026-12-22)
- [D5-8] cURL examples take the date from one shell variable (next Tuesday, GNU/BSD one-liner, manual fallback); every endpoint and status, real responses (2026-12-22)
- [D5-10] Phase 5 review (Codex on PR #17): `booking.conflict` is counted by `BookingTelemetry.countConflict` right after the clash is classified, before any follow-up query, so a failing replacement lookup cannot lose it; the action line is logged separately (`logConflict`) (2026-12-22)
- [D5-11] Phase 5 review: one rule for unexpected exceptions, `ErrorCode.forUnexpected`: temporary infrastructure failures (DataAccessResourceFailure, TransientDataAccessResource, QueryTimeout, CannotCreateTransaction) -> 503 `SERVICE_UNAVAILABLE` (new code, category UNAVAILABLE) with `Retry-After: 5`, else 500 `INTERNAL_ERROR`; used by `ApiExceptionHandler` (status) and `BookingTelemetry` (outcome reason) so they never disagree (2026-12-22)
- [D6-1] Shifts: table `technician_shift` (V2), weekly intervals per technician, local time, 15-minute grid, no overlap; no rows = the dealership's opening hours; with rows, a day without a row is off (2026-12-22)
- [D6-2] Shifts loaded once per flow by `SchedulingDataLoader.shifts`; one predicate `TechnicianShifts.allows` for F1.6, F1.8c (+0 queries), F4 and F5; filtered in Java, not JPQL (DST, same reason as opening hours). Review adjustment 4: no shift query when a listing day or a suggestion walk has no candidate (2026-12-22)
- [D6-3] Shift check in the application only; off shift = not available, reason stays `NO_QUALIFIED_TECHNICIAN_AVAILABLE` (no new 409 reason); gap: a shift edited between the pre-check and the insert can let one off-shift booking through (2026-12-22)
- [D6-4] Idempotency-Key: table `idempotency_key` (V3), canonical request hash, no TTL; key row FIRST in the attempt transaction, `appointment_id` nullable and set in the same transaction (invariant: a committed row always has it); no `nextval` pre-reservation (tech lead review item 1) (2026-12-22)
- [D6-5] Only a 201 stores a key; replay = 201 + same Location + `Idempotent-Replayed: true`, re-reading the appointment as it is now (CANCELLED after a cancel); same key + different request -> 422 `IDEMPOTENCY_KEY_REUSED` (BUSINESS_RULE, no args); storing the original body (`response_body jsonb`) is a future extension (2026-12-22)
- [D6-6] Same-key race: the loser waits on `idempotency_key_pk`, gets 23505 (matched by name), replays or refuses; not a `booking.conflict`; outcome `replayed`; the key appears in the log line (2026-12-22)
- [D6-7, D6-8] Create customer/vehicle endpoints and the VIN rule: designed, not built; T6.3 cut by the tech lead (2026-12-22), see "Future extensions" in `docs/assumptions.md`
- [D6-9] WITHDRAWN 2026-12-22 (with the T6.3 cut): `logging.level.org.hibernate.orm.jdbc.error=ERROR` removed; without create endpoints nothing produces a duplicate VIN, so the setting had no test and only hid Hibernate's SQL error lines. Future extension together with the create endpoints
- [D6-10] Idempotency-Key format checked in the controller (`IdempotencyKeyHeader`), not with `@Pattern` (method validation would change how body errors are reported); 400 INVALID_REQUEST with the fixed reason `ErrorCode.REASON_INVALID_IDEMPOTENCY_KEY`; the detail starts with "Malformed request body" because the template is unchanged on purpose (2026-12-22)
- [D6-11] The compose `test` service mounts `./docs/api` read-only (the image holds only src, pom.xml, mvnw, .mvn, lombok.config); Dockerfile unchanged; Docker Compose counts as verified only when plain `docker compose run --rm test` is green (2026-12-22)
- [D6-12] A request with an Idempotency-Key that ends as NOT_BOOKABLE reads its key once more before the 409 (F5.2a): same hash -> replay, different -> 422; closes the window between the F1.2a lookup and the pre-check (2026-12-22)
- [D7-1] Swagger UI "Try it out" is prefilled by `booking/web/TryItOutExamples` (springdoc `OpenApiCustomizer`, no controller change): booking body = vehicle 1, oil change, London, the next Tuesday 09:00 London time from the injected `Clock` (instant only), so it never goes stale and the committed spec stays deterministic under the test clock (D5-7); availability params 1 / 1 / that day; appointment ids 1; no example for `Idempotency-Key` or `vehicleId` (the header's schema example from Phase 6 is removed too, because Swagger UI prefills from it). springdoc caches the spec, so the day is fixed at the first `/v3/api-docs` call after start (2026-12-22, tech lead request; clock-based form chosen by the AI, for review)
- [D5-9] Reference data as feature `catalog` (`catalog/web`, `catalog/service`); ArchUnit: every `web` package must not see `domain`, `common` must not see `catalog`, `catalog` must not see `booking` (2026-12-22)

## Package structure (P-8 revised, P-11)
Base package `vuluu.com.keyloopservicescheduler` (unchanged).
```
booking/web/          controllers + dto/ (request/response records); validation with jakarta.validation
booking/service/      services, BookingRules, AvailabilityChecker, CandidateOrdering, entity<->DTO mappers
domain/               JPA entities + Spring Data repositories, shared by all features
common/config/        Spring config (Clock bean, TransactionConfig: readOnlyTx / readCommittedTx templates)
common/error/         ErrorCode (single catalogue, P-9: code + Category + status + message), Resource,
                      BusinessException, one @RestControllerAdvice (RFC 9457 + code)
common/web/dto/       response DTO records shared by features and common/error (StartTimeResponse)
common/observability/ request id filter (generic; booking telemetry lives in booking/service)
catalog/web/          reference data controller + dto/ (Phase 5, T5.6)
catalog/service/      reference data reads and mapping (Phase 5, T5.6)
```
- Spring beans take dependencies through Lombok `@RequiredArgsConstructor` on `private final` fields (R4-4); add a hand-written constructor only when it does more than assign fields.
- DTOs are `record`s. Entities never leave `booking/service`; services return DTOs. Mappers are hand-written (no MapStruct) and live in `booking/service`.
- No `web` package depends on `domain`; `domain` must not depend on `booking`; `common` must not depend on `booking` or `catalog`; `catalog` must not depend on `booking`. Enforced by `ArchitectureTest`.
- Database reads of the scheduling flows go through `booking/service/SchedulingDataLoader`; `SlotFinder` only computes (Phase 4 review).
- Time-based rules take an injected `Clock`, never `Instant.now()`.
- Errors: every code, its group (`ErrorCode.Category`: VALIDATION 400, NOT_FOUND 404, CONFLICT 409, CONFLICT_REASON, BUSINESS_RULE 422, INTERNAL 500, UNAVAILABLE 503) and its message template live only in `common/error/ErrorCode.java`. Throw `new BusinessException(code, args...)`; no free-text messages. Any other exception is classified by `ErrorCode.forUnexpected` (503 or 500, D5-11). Only `common/error` builds `ProblemDetail` (ArchitectureTest); `ErrorCodeTest` pins the classification.
- Style: `.editorconfig` (UTF-8, LF, 2-space indent, 120 columns). Every test `@DisplayName` names its REQ/OQ/BR/P id.
- New features follow the same shape (`<feature>/web`, `<feature>/service`); create only the layers a feature needs.
- Flows F1..F5 are defined in [docs/plan.md](docs/plan.md) section 1, rule 9.

Implementation plan: [docs/plan.md](docs/plan.md). Work proceeds one phase at a time; each phase is reviewed by the tech lead before the next starts.

