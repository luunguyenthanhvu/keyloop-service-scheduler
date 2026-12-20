# Unified Service Scheduler

Keyloop technical assessment, **Scenario A: Unified Service Scheduler** (Ownership domain), **backend layer**.

A REST API that books a dealership service appointment for a vehicle, service type and desired start time. Before confirming, it checks that a **qualified technician** and a **compatible service bay** are both free for the **entire service duration**, then persists an appointment linking customer, vehicle, technician and bay. Double booking is impossible even under concurrent requests: PostgreSQL exclusion constraints enforce it.

| Deliverable | Where |
|---|---|
| System Design Document | [docs/system-design.md](docs/system-design.md) (architecture, data flow, concurrency, technology choices, observability, assumptions, GenAI in design) |
| API contract (client mock) | [docs/api/openapi.yaml](docs/api/openapi.yaml), Swagger UI at `/swagger-ui.html` |
| cURL examples (client mock) | [docs/curl-examples.md](docs/curl-examples.md) |
| Requirements and decisions | [docs/requirements.md](docs/requirements.md), [docs/open-questions.md](docs/open-questions.md) |
| AI collaboration record | [docs/ai-log.md](docs/ai-log.md), and the narrative [below](#ai-collaboration-narrative) |

## Quick start

**Prerequisites:** Docker. For options 2 and 3 also Java 21 (the Maven wrapper downloads Maven).

### Option 1: everything in Docker (no local Java)
```bash
docker compose up --build
```

### Option 2: run from source (PostgreSQL started for you)
```bash
./mvnw spring-boot:run
```
`spring-boot-docker-compose` starts the `postgres` service from `compose.yaml` and connects to it.

### Option 3: your own PostgreSQL 16
```bash
DB_URL=jdbc:postgresql://localhost:5432/scheduler DB_USER=... DB_PASSWORD=... \
SPRING_DOCKER_COMPOSE_ENABLED=false ./mvnw spring-boot:run
```

Then open **http://localhost:8080/swagger-ui.html** or follow [docs/curl-examples.md](docs/curl-examples.md). Flyway creates the schema and loads demo data: two dealerships (Saigon, Reading), four service types, bays of three types, technicians with different skills, five vehicles.

```bash
curl -i -X POST http://localhost:8080/api/v1/appointments -H 'Content-Type: application/json' \
  -d '{"dealershipId":1,"vehicleId":2,"serviceTypeId":3,"startTime":"2027-01-04T09:00:00+07:00"}'
```
(Use a weekday within the next 90 days.)

## Tests

```bash
./mvnw verify            # needs Docker: Testcontainers starts postgres:16-alpine
```
Without Docker, point the tests at an existing **empty** PostgreSQL 16 database:
```bash
TEST_DB_URL=jdbc:postgresql://localhost:5432/scheduler_test TEST_DB_USER=postgres TEST_DB_PASSWORD=... ./mvnw verify
```

54 tests. Integration tests run against real PostgreSQL (H2 cannot run exclusion constraints) and create their own data; they do not rely on the demo seed.

| Suite | What it proves |
|---|---|
| `BookingRulesTest` | 15-minute grid in dealership local time, opening hours (including London DST), past and 90-day horizon, cancellation cut-off. Fixed `Clock`. |
| `BookingApiIntegrationTest` | REQ-1 to REQ-3 over HTTP: success with 201 + Location; each refusal reason; partial overlap; back-to-back allowed; wrong bay type never used; same vehicle; 400/404/422 cases; client cannot send an end time; cancel frees the slot; availability endpoint agrees with booking. |
| `ConcurrentBookingIntegrationTest` | REQ-2.8. A natural race (20 threads, last slot: exactly 1 confirmed, 19 × 409, one row in the DB) and deterministic forced races (`SLOT_TAKEN_CONCURRENTLY`; retry replaces only the clashing technician; same vehicle is not retried). |
| `ExclusionViolationsTest`, `AvailabilityResultTest`, `RequestIdFilterTest`, `ObservabilityIntegrationTest` | Constraint-name mapping, reason ordering, request-id safety, health and Prometheus metrics. |

**Mutation check:** deleting the technician and bay exclusion constraints from the migration makes the race tests fail, so they really test the database guarantee.

## API at a glance

| | |
|---|---|
| `POST /api/v1/appointments` | Book. Body: `dealershipId`, `vehicleId`, `serviceTypeId`, `startTime` (ISO-8601 with offset). 201 + `Location`. |
| `GET /api/v1/appointments/{id}` | Read. |
| `POST /api/v1/appointments/{id}/cancel` | Cancel (frees the slot). |
| `GET /api/v1/availability` | Is one start time bookable? Same check as booking, no reservation. |
| `GET /api/v1/dealerships`, `/service-types`, `/vehicles` | Reference data. |

Errors are RFC 9457 problem details with a `code`. A 409 lists **every** reason that applies: `NO_QUALIFIED_TECHNICIAN_AVAILABLE`, `NO_BAY_AVAILABLE`, `VEHICLE_ALREADY_BOOKED` (with `conflictingAppointmentId`), or `SLOT_TAKEN_CONCURRENTLY` when a concurrent booking won the race.

## Design highlights

- **The database is the final judge.** Three `EXCLUDE USING gist` constraints on half-open `tstzrange`s (technician, bay, vehicle), partial on `CONFIRMED`. The pre-check uses the same predicate, so the two never disagree and the pre-check uses the constraints' indexes.
- **Retry done right.** Each insert attempt runs in its own transaction (PostgreSQL aborts a transaction after a failed statement). On `23P01` the constraint name tells which resource clashed; only that one is replaced. At most 3 attempts.
- **The server owns time.** The end time is computed from the service type's duration and snapshotted; clients cannot send it. Start times must sit on a 15-minute grid in the dealership's own time zone; opening hours follow that zone, including DST.
- **Observable by default.** JSON logs with a validated `X-Request-Id`, booking outcome, latency and retry metrics, health probes.

Full reasoning, alternatives and the assumed scale are in [docs/system-design.md](docs/system-design.md).

## Project structure

```
src/main/java/vuluu/com/keyloopservicescheduler/
  api/            REST controllers, request record, RFC 9457 error mapping
  booking/        BookingService, BookingRules, AvailabilityChecker, retry and constraint mapping
  domain/         JPA entities and repositories (availability queries in native SQL)
  observability/  X-Request-Id filter, booking metrics
  config/         Clock, OpenAPI metadata
src/main/resources/db/migration   Flyway schema (constraints live here)
src/main/resources/db/seed        demo data (run profile only)
docs/                             design, requirements, decisions, API contract, cURL, AI log
```

## AI Collaboration Narrative

> **Draft for the tech lead to edit into their own words before submission.** It lists what actually happened; see [docs/ai-log.md](docs/ai-log.md) for the session-by-session record.

**Strategy: I acted as tech lead; the AI tools were the engineering team.** I used Claude Code in the terminal for context and design, and Claude on claude.ai as an independent reviewer of every proposal and, later, as the implementer working on a feature branch. The rules were written down in [CLAUDE.md](CLAUDE.md) before any code: the AI proposes and argues, I decide; nothing counts as working without a passing test or command output; one decision at a time; never change an agreed decision or the schema silently.

**Context before code.** The first session produced no code at all: a verbatim copy of the brief, requirements as testable Given/When/Then with IDs, a domain glossary that separates what the brief says from general domain knowledge, and 25 open questions with options and trade-offs. Every ambiguity became a recorded decision (OQ-1 to OQ-26) that the tests and commits reference.

**Verification and refinement.** Reviewing the AI's proposals changed the design in concrete ways:
- My own original prompt said "retry the next candidate after 23P01". The AI pointed out that PostgreSQL aborts the transaction after a failed statement, so each attempt now runs in its own transaction.
- I rejected a configurable grid size (two sources of truth with the database CHECK) and a "which refusal reason comes first" rule (no basis in the brief: we report all reasons). I added a reason for lost races, `SLOT_TAKEN_CONCURRENTLY`.
- The AI showed that a single race test asserting one reason would be flaky; we split it into a natural race and deterministic forced races.
- I added request-id validation against log injection and forbade cancelling a started appointment.

**Owning the final quality.**
- The schema's constraints were exercised directly in PostgreSQL before any Java existed.
- All tests run against real PostgreSQL, never H2.
- **Mutation testing caught a weak test:** with the exclusion constraints deleted, the first version of the natural race test still passed because the threads did not actually overlap. The test now adds a realistic delay between check and insert, asserts that at least one loser was stopped by the database, and fails when the constraints are removed.
- I reviewed the AI-written code on a feature branch and ran `./mvnw verify` locally with Docker before merging.
