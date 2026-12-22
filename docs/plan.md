# Implementation Plan: Unified Service Scheduler (Scenario A, backend)

**Status: APPROVED by the tech lead on 2026-12-21.** Implementation choices P-1 to P-10 are decided in section 6. Work proceeds **one phase at a time**: implement, show evidence, tech lead reviews, then the next phase starts.

- Decisions: [open-questions.md](open-questions.md) (OQ-1 to OQ-26), summarised in [CLAUDE.md](../CLAUDE.md).
- Requirements: [requirements.md](requirements.md) (REQ-x.y).
- Deadline: **Wed 23 Dec 2026, 22:00 (UTC+7)**. Target: submission ready by **21:00**.

---

## 1. Ground rules for execution

1. **Phase gate.** Each phase ends with a short report: what changed (per file), test output, and anything not verified. The tech lead approves before the next phase starts.
2. **Branches.** One branch per phase from `main` (`feat/p1-schema`, `feat/p2-booking`...), merged by the tech lead through a PR.
3. **Evidence.** A phase is done only when its exit criteria are shown passing (test output or command output), not when code is written.
4. **Prototype branch.** `feat/booking-core` is a **temporary prototype** written ahead of the plan by Claude (claude.ai). It was not reviewed. It may be used as a reference to save time, but any code taken from it is re-reviewed inside the phase that needs it, and it is never merged.
5. **AI log.** Each phase appends an entry to [ai-log.md](ai-log.md): what was delegated, what the AI got wrong, what the tech lead changed or rejected.
6. **Commits.** AI tools never commit or push. They hand over the changed files, a per-file changelog and a suggested commit message (with REQ/OQ IDs). The tech lead reviews, runs `./mvnw verify` and commits under their own name.
7. **Tracking.** Each phase has a GitHub issue (#2 plan approval, #3 to #10 for Phases 0 to 7); the PR closes it.
8. **Architecture docs** ([architecture/](architecture/)). (a) Agents read `docs/architecture/` before writing code. (b) A PR that changes structure (tables, keys, constraints, containers, packages) or a flow updates the affected diagram in the same PR. (c) Flows F1..F5 each get a Mermaid `sequenceDiagram` with numbered steps `Fx.y`, drawn in the phase that implements the flow, and exactly one test `FxFlowIT` (MockMvc + Testcontainers) that asserts step by step.
9. **Flows F1..F5** (defined 2026-12-21, tech lead Q8):
   - **F1 Create booking** (Phase 2): `POST /api/v1/appointments`, validation, rules, availability check, insert, `201` + `Location`; then `GET` by id.
   - **F2 Lost race and retry** (Phase 3): exclusion violation 23P01, constraint name, replace the clashing resource, max 10 attempts (was 3; D3-4, 2026-12-22). **Amended 2026-12-22 (Phase 4 step 0, tech lead option a):** F2 has no entry point of its own, so it is drawn inside F1 as steps F1.8a-F1.8f ([architecture/flows/f1-create-booking.md](architecture/flows/f1-create-booking.md)), and `BookingConcurrencyIT` is its flow test. This is the one exception to rule 8c's "one diagram and exactly one `FxFlowIT` per flow"; there is no `f2-*.md` and no `F2FlowIT`.
   - **F3 Cancel** (Phase 4): `POST /api/v1/appointments/{id}/cancel`.
   - **F4 Day availability** (Phase 4): `GET /api/v1/dealerships/{id}/availability`.
   - **F5 Suggested start times** (Phase 4): `suggestedStartTimes` in the 409 body.

Priority labels: **MUST** (required by the brief or for correctness), **SHOULD** (agreed, do after all MUSTs), **NICE** (only if time remains).

---

## 2. Data model (target after Phase 1)

| Table | Purpose | Key rules |
|---|---|---|
| `dealership` | Workshop | `time_zone` (IANA) (OQ-1) |
| `dealership_opening_hours` | Weekly opening intervals | `(dealership_id, day_of_week, opens, closes)`; `closes > opens`; several rows per day allowed (lunch break); intervals of one day must not overlap; no row = closed (OQ-3) |
| `skill` | Technician qualification | `code` UNIQUE (OQ-9) |
| `service_type` | Catalogue of jobs | `default_duration_minutes` > 0 and multiple of 15; `required_skill_id`; `required_bay_type` (OQ-4, OQ-5, OQ-9, OQ-10) |
| `dealership_service_duration` | Per-dealership duration override | PK `(dealership_id, service_type_id)`; duration > 0, multiple of 15 (OQ-4) |
| `service_bay` | Physical bay | belongs to one dealership; `bay_type` GENERAL/EV/ALIGNMENT (OQ-10, OQ-12) |
| `technician`, `technician_skill` | People and skills | technician belongs to one dealership (OQ-12) |
| `customer`, `vehicle` | Owners and cars | VIN UNIQUE, 17 chars, no I/O/Q; `owner_customer_id` NOT NULL (OQ-13, OQ-14) |
| `appointment` | Booking | snapshot `start_at`, `end_at`, `customer_id`; status CONFIRMED/CANCELLED; **3 exclusion constraints** (technician, bay, vehicle) on `tstzrange(start_at, end_at, '[)')` WHERE CONFIRMED (OQ-2, OQ-17, OQ-20) |

NICE (OQ-11): `technician_shift(technician_id, day_of_week, starts, ends)`.

## 3. API (target)

| Endpoint | Priority | Phase |
|---|---|---|
| `POST /api/v1/appointments` (201 + Location; 400/404/409/422) | MUST | 2, 3 |
| `GET /api/v1/appointments/{id}` | MUST | 2 |
| `POST /api/v1/appointments/{id}/cancel` | MUST | 4 |
| `GET /api/v1/dealerships/{id}/availability?serviceTypeId=&date=[&vehicleId=]` | SHOULD | 4 |
| `suggestedStartTimes` in the 409 body | SHOULD | 4 |
| `GET /api/v1/dealerships`, `/service-types` (reference data) | NICE | 5 |
| `Idempotency-Key`, create customer/vehicle | NICE | 6 |

---

## 4. Phases and tasks

### Phase 0: Dependency spike (MUST, 0.75 h, Mon evening)
Goal: prove the stack builds and tests run before any feature work (OQ-26).

| ID | Task |
|---|---|
| T0.1 | Add dependencies: web MVC, validation, data JPA, Flyway (+ PostgreSQL module), PostgreSQL driver, actuator, Prometheus registry, springdoc (Boot 4 line), Testcontainers PostgreSQL. Keep Lombok, remove devtools (P-1) |
| T0.2 | `compose.yaml` with `postgres:16-alpine` |
| T0.3 | Test base class: Testcontainers PostgreSQL 16 only (P-5 rejected); one empty context test |

**Exit:** `./mvnw verify` green on the tech lead's machine (Docker); `./mvnw spring-boot:run` starts and `/actuator/health` is UP. Time-box 45 min; if it fails, stop and report.

### Phase 1: Schema, seed and domain (MUST, 1.5 h, Mon evening)

| ID | Task | Refs |
|---|---|---|
| T1.1 | `V1__schema.sql`: all tables in section 2, CHECKs, three named exclusion constraints, indexes | OQ-2..5, 9, 10, 12..14, 17, 20 |
| T1.2 | `db/seed/V100__demo_data.sql`: 2 dealerships in different zones and **different hours** (one with a lunch break); one override duration; a free-but-unqualified technician; a free bay of the wrong type | OQ-3, 4, 9, 10, 15 |
| T1.3 | JPA entities and repositories; `ddl-auto=validate` | |
| T1.4 | **Database rule tests** (SQL level): overlap on technician / bay / vehicle rejected with the expected constraint name; back-to-back accepted; CANCELLED overlap accepted; bad VIN rejected; off-grid duration rejected; overlapping opening intervals rejected | REQ-2.8, OQ-2 |

**Exit:** migrations apply on a clean database; T1.4 tests green; schema reviewed by the tech lead.

### Phase 2: Rules and the booking happy path (MUST, 2.5 h, Mon/Tue)

| ID | Task | Refs |
|---|---|---|
| T2.1 | `BookingRules` (pure, injected `Clock`): grid in local time (400); past / 90-day horizon (422); appointment must fit one opening interval of that dealership (422) | OQ-3, 5, 21 |
| T2.2 | Duration resolution: override else default; `end_at` computed by the server | OQ-4 |
| T2.3 | `AvailabilityChecker`: free qualified technicians, free compatible bays, vehicle clashes; JPQL overlap predicate `a.startAt < :end AND a.endAt > :start`, equivalent to the constraints' `[)` ranges (P-2) | REQ-2.1..2.7, OQ-9, 10, 20 |
| T2.4 | `BookingService` (no retry yet): prepare in a read-only transaction, refuse with all reasons, insert | REQ-1, REQ-3, OQ-6, 8, 14 |
| T2.5 | `POST` + `GET /appointments`; request record without end/duration; unknown fields -> 400 | OQ-4, 16 |
| T2.6 | `ApiExceptionHandler`: RFC 9457 with `code`, `reasons` | OQ-22 |
| T2.7 | Tests: rules unit tests (incl. lunch break, DST zone, override duration); API tests for success, each refusal reason, partial overlap, back-to-back, wrong bay type, 400/404/422 cases | REQ-1..3 |

**Exit:** all REQ-1 to REQ-3 acceptance criteria covered by green tests; cURL happy path works on seed data.

### Phase 3: Concurrency (MUST, 2 h, Tue)

| ID | Task | Refs |
|---|---|---|
| T3.1 | Each insert attempt in its own READ COMMITTED transaction; `saveAndFlush` | OQ-17 |
| T3.2 | Map SQLSTATE 23P01 + constraint name to TECHNICIAN / BAY / VEHICLE (read from the PostgreSQL error, not message text); retry only for ours | OQ-8 |
| T3.3 | Retry: replace only the clashing resource, max 10 attempts (was 3; D3-4, 2026-12-22), then `SLOT_TAKEN_CONCURRENTLY`; vehicle clash -> `VEHICLE_ALREADY_BOOKED` + `conflictingAppointmentId`, no retry | OQ-6, 17, 20 |
| T3.4 | Test seam between pre-check and insert (P-3) | |
| T3.5 | **Natural race test**: N threads, last slot: exactly 1 confirmed, others 409 with any of the reasons, exactly one overlapping row in the database; simulated pre-insert delay so the race really happens (P-4) | REQ-2.8 |
| T3.6 | **Forced race tests**: no alternative -> `SLOT_TAKEN_CONCURRENTLY`; free second technician -> only the technician replaced; same vehicle -> `VEHICLE_ALREADY_BOOKED` | OQ-6, 8, 20 |
| T3.7 | **Mutation check** (manual, recorded in ai-log): remove the exclusion constraints and show the race tests fail | |

**Exit:** concurrency tests green 5 runs in a row; T3.7 evidence recorded.

### Phase 4: Cancel, day availability, suggestions (MUST + SHOULD, 2.5 h, Tue)

| ID | Task | Priority | Refs |
|---|---|---|---|
| T4.1 | Cancel endpoint: CONFIRMED -> CANCELLED; twice -> 409; started -> 422; slot becomes free | MUST | OQ-19 |
| T4.2 | Day availability: candidate starts on the grid inside the day's opening intervals (dealership zone), resources loaded with one query per type, computed in memory | SHOULD | OQ-7 |
| T4.3 | Test: **every listed start time can be booked**, and booking one removes it from the list | SHOULD | OQ-7 |
| T4.4 | `suggestedStartTimes` on 409: next 3 bookable starts after the desired time, same day then following open days, within the 90-day window | SHOULD | OQ-6 |

**Exit:** tests green; cURL demo: refused booking shows suggestions; booking a suggestion succeeds.

### Phase 5: Observability and API polish (MUST, 1.5 h, Tue/Wed)

| ID | Task | Refs |
|---|---|---|
| T5.1 | `X-Request-Id` filter with safe-pattern check; MDC; echoed header | OQ-24 |
| T5.2 | JSON logs under a `json` profile, enabled in the Docker `app` service (P-6); one log line per booking outcome and per lost race | OQ-24 |
| T5.3 | Metrics `booking.outcome{result,reason}`, `booking.duration`, `booking.conflict{resource}` (renamed from `booking.retry`, D5-5, 2026-12-22); actuator health/info/prometheus | OQ-24 |
| T5.4 | OpenAPI metadata, export `docs/api/openapi.yaml`; `docs/curl-examples.md` run against seed data | REQ-4.3 |
| T5.5 | **Moved forward and done in the Phase 1 branch (2026-12-21).** Multi-stage `Dockerfile` (`build`, `test`, `runtime` stages) + `app` service (profile `demo`) and `test` service in compose: running and testing need only Docker (P-7, revised) | |
| T5.6 | NICE: read-only `GET /dealerships`, `/service-types` | OQ-15 |

**Exit:** tests for request id and metrics green; `docker compose up --build` works on the tech lead's machine; every cURL example verified.

### Phase 6: Nice-to-have (NICE, only if Phases 0-5 are merged by Tue night)
In this order: T6.1 technician shifts (OQ-11); T6.2 `Idempotency-Key` (OQ-18); T6.3 create customer/vehicle endpoints (OQ-13). Anything not done goes to "future extensions" in the design doc. **Status 2026-12-22:** T6.1 and T6.2 done; T6.3 cut by the tech lead (listed under "Future extensions" in [assumptions.md](assumptions.md), for the design doc T7.1).

### Phase 7: Documentation, video, submission (MUST, 3 h, Wed)

| ID | Task |
|---|---|
| T7.1 | `docs/system-design.md`: architecture diagram, components, data model, booking sequence, concurrency proof, technology choices, observability, assumed scale, assumptions table, GenAI in design |
| T7.2 | `README.md`: build/run/test, API at a glance, test overview; **AI Collaboration Narrative written by the tech lead** |
| T7.3 | Final `ai-log.md` pass; requirements checklist ticked |
| T7.4 | Final check on a clean clone: `./mvnw verify`, `docker compose up --build`, cURL examples |
| T7.5 | Record the 5-10 minute video; reply to the recruiter with the repo and video links |

**Status 2026-12-22:** T7.1 done. T7.2 done; the AI Collaboration Narrative was drafted by the AI at the tech lead's request and waits for the tech lead's review. T7.3 done (requirements.md section 3 ticked with links; open ai-log items listed in the Phase 7 entry for the tech lead). T7.4 done on a clean clone from GitHub (`9028fba`): `docker compose run --rm test`, `docker compose up --build`, the Postman collection and the README quick start (the local-JDK `./mvnw verify` was not run: the host JDK is 17, P-7 makes Docker the supported path). Added at the tech lead's request: [manual-testing.md](manual-testing.md) and a Postman collection. T7.5 open (tech lead).

---

## 5. Schedule

| When | Phases | Hours |
|---|---|---|
| Mon 21 evening | 0, 1, start 2 | ~4 |
| Tue 22 evening | finish 2, 3, 4, 5 | ~5 |
| Wed 23 day/evening | 7 (6 only if Tue finished early) | ~3-4 |

If behind: cut Phase 6 first, then T4.4, then T4.2-T4.3 (move to future extensions). Never cut Phase 3.

---

## 6. Implementation choices (decided 2026-12-21)

These came from the prototype branch. The tech lead decided each one on 2026-12-21; the "Decision" column is binding.

| ID | Proposal (from the prototype) | Decision |
|---|---|---|
| P-1 | Remove Lombok and devtools; DTOs as Java records | **Changed.** Keep Lombok for entities (familiar to the team, easy to explain). No `@Data` on JPA entities (`@Getter`/`@Setter`/`@NoArgsConstructor` only) to avoid `equals`/`hashCode` problems with Hibernate proxies. devtools removed (Docker-first, P-7). **Revised 2026-12-21 (Phase 2, Q3): request/response DTOs are Java `record`s**, no Lombok on DTOs |
| P-2 | Availability queries in native SQL with the same `tstzrange && ...` predicate as the constraints | **Changed.** JPQL by default (`a.startAt < :end AND a.endAt > :start`, equivalent to `[)` overlap). Native SQL only where JPQL cannot express the query, with the reason written next to it. Agreement with the constraints is proven by boundary tests |
| P-3 | A small test seam (`BookingAttemptListener`, no-op in production) called just before each insert | **Accepted.** Needed for deterministic forced-race tests |
| P-4 | Natural race test with a simulated ~100 ms pre-insert delay | **Accepted.** Delay injected only in tests, through the P-3 seam; without it the race test passes even with the constraints removed |
| P-5 | Tests can use an existing database via `TEST_DB_URL` as well as Testcontainers | **Rejected.** Development runs on the tech lead's machine with Docker; Testcontainers only, one way to run tests |
| P-6 | JSON (ECS) logs always on, including local runs | **Changed.** JSON logs under a `json` profile; readable logs locally; the Docker `app` service enables `json` |
| P-7 | `Dockerfile` and an `app` service in `compose.yaml` (ignored by spring-boot-docker-compose) | **Accepted, Docker-first; revised 2026-12-21: tests too.** Only Docker is needed to run **and** to test. `docker compose up --build` runs `postgres` + `app` (profile `demo`); `docker compose down -v` after each run resets the data (also avoids the V100/V2 risk in section 7). `docker compose run --rm test` runs `./mvnw verify` in a JDK 21 container; Testcontainers reaches the host daemon through the mounted Docker socket and `host.docker.internal`. A local JDK 21 remains optional for development: `./mvnw spring-boot:run` starts only `postgres` (`spring.docker.compose.start.arguments`) |
| P-8 | Packages `api`, `booking`, `domain`, `observability`, `config` | **Accepted** (by feature/responsibility). **Revised 2026-12-21 (Phase 2, Q1): hybrid package-by-feature.** `api` -> `booking/web` (controllers, `dto` records); `booking/service` (services, rules, availability, hand-written entity<->DTO mappers); `domain` stays shared (entities + repositories, used by every feature); `config` -> `common/config`; error model in `common/error`; `observability` -> `common/observability`. Base package unchanged. Entities are not split per feature: `Appointment` references all of them, so per-feature domain packages would only add cross-imports. Entities never leave `booking/service` |
| P-11 | ArchUnit test for the package rules (added 2026-12-21, Phase 2, Q4) | **Accepted.** `archunit-junit5` test scope; `ArchitectureTest`: `booking.web` does not depend on `domain` (mappers therefore live in `booking.service`, option b); `domain` does not depend on `booking` |
| P-9 | Error codes: `INVALID_REQUEST`, `START_TIME_NOT_ON_GRID`, `NOT_FOUND`, `NOT_BOOKABLE`, `START_TIME_IN_PAST`, `START_TIME_BEYOND_HORIZON`, `OUTSIDE_OPENING_HOURS`, `APPOINTMENT_ALREADY_CANCELLED`, `APPOINTMENT_ALREADY_STARTED` | **Accepted, extended.** Plus the 409 `reasons[]` values from OQ-6/OQ-20: `NO_QUALIFIED_TECHNICIAN_AVAILABLE`, `NO_BAY_AVAILABLE`, `VEHICLE_ALREADY_BOOKED`, `SLOT_TAKEN_CONCURRENTLY`. One enum is the single source of all codes |
| P-10 | Rule for AI tools: do not read or write outside the repository without permission | **Accepted, extended.** Also: AI tools never commit or push (section 1, rule 6). Both rules in CLAUDE.md |

## 7. Risks

| Risk | Mitigation |
|---|---|
| JPQL pre-check disagreeing with the exclusion constraints (P-2) | Same half-open rule in both; boundary tests (back-to-back accepted, 1-minute overlap refused) at API and SQL level |
| Boot 4 library mismatch (springdoc, Testcontainers 2, Jackson 3) | Phase 0 spike, time-boxed |
| Race tests that do not really race | Simulated delay + "a loser was stopped by the database" assertion + mutation check (T3.7) |
| Opening hours across DST | Rules evaluated in dealership local time; unit test with Europe/London |
| Day availability disagreeing with booking | Test T4.3 books every listed slot |
| Scope creep vs deadline | Phase gates; cut order in section 5 |
| AI working ahead of approval (happened once) | Phase gates; prototype treated as reference only |
| Demo seed is `V100` in `db/seed`: once a database has run V100 (demo profile), a later `V2` is a pending migration below the current version, so Flyway validation fails there (`outOfOrder` stays off on purpose). Running the default profile on a demo database also shows demo data | Reset the local demo database with `docker compose down -v` after adding a migration. Tests are unaffected (fresh Testcontainers database per context). If this becomes painful, move the seed to a repeatable `R__` script or Flyway callback (needs tech lead approval). **Phase 6 (V2, V3, V101) hits this: run `docker compose down -v` before running Phase 6.** |
