# Keyloop Service Scheduler

Backend for **Scenario A: Unified Service Scheduler** of the Keyloop technical assessment. A REST API lets a service advisor book a service appointment for a vehicle, service type and dealership at a desired time. The booking is confirmed only if a qualified technician **and** a compatible service bay are free for the whole service duration. It is then stored as an appointment linking customer, vehicle, technician and bay. Double booking is prevented by PostgreSQL exclusion constraints, so it holds even under concurrent requests.

- **System design document:** [docs/system-design.md](docs/system-design.md)
- **API contract:** [docs/api/openapi.yaml](docs/api/openapi.yaml) (Swagger UI at http://localhost:8080/swagger-ui.html while the app runs)
- **cURL examples for every endpoint and status, with real responses:** [docs/curl-examples.md](docs/curl-examples.md)
- **Try it by hand in Swagger UI or Postman:** [docs/manual-testing.md](docs/manual-testing.md) (Postman collection: [docs/postman/](docs/postman/keyloop-service-scheduler.postman_collection.json))
- **AI Collaboration Narrative:** [below](#ai-collaboration-narrative); session log in [docs/ai-log.md](docs/ai-log.md)

Java 21 · Spring Boot 4.2 · PostgreSQL 16 · Flyway · Testcontainers · Docker Compose

---

## Run it

The only requirement is **Docker** (Docker Desktop on Windows/macOS, or Docker Engine with the Compose plugin). No local JDK is needed.

```bash
docker compose up --build        # builds the app image, starts PostgreSQL and the app on http://localhost:8080
```

The app runs with the `demo` profile (two dealerships, technicians, bays, customers and vehicles are seeded) and the `json` profile (ECS JSON logs). Stop it and delete its data with:

```bash
docker compose down -v           # the next start begins again from the seed
```

Always use `down -v` before starting again after pulling new migrations: Flyway refuses a database that already ran the demo seed when an older-numbered schema migration appears.

### Try it

Run these in a Bash shell (Git Bash or WSL on Windows; in Windows PowerShell `curl` is a different command). Bookings must be in the future and at most 90 days ahead, so the date is computed:

```bash
BASE=http://localhost:8080
DAY=$(date -d "next tuesday" +%F 2>/dev/null || date -v+1d -v+tue +%F)   # GNU date || BSD/macOS date

curl -s "$BASE/api/v1/dealerships"                                                  # reference data
curl -s "$BASE/api/v1/dealerships/1/availability?serviceTypeId=1&date=$DAY"         # free start times that day
curl -si -X POST "$BASE/api/v1/appointments" -H 'Content-Type: application/json' \
  -d "{\"vehicleId\": 1, \"serviceTypeId\": 1, \"dealershipId\": 1, \"startTime\": \"${DAY}T09:00:00Z\"}"
curl -s "$BASE/api/v1/appointments/1"                                               # the stored appointment
```

The booking answers `201 Created` with a `Location` header and the assigned technician and bay. Every refusal and the full demo story are in [docs/curl-examples.md](docs/curl-examples.md).

| Seed data (demo profile) | |
|---|---|
| Dealerships | 1 London (Europe/London, Mon-Fri 08:00-17:00), 2 Ho Chi Minh (Asia/Ho_Chi_Minh, Mon-Sat 08:00-12:00 and 13:00-17:30) |
| Service types | 1 oil change 60 min, 2 annual service 120 min (150 in Ho Chi Minh), 3 EV battery check 90 min (EV bay and EV skill), 4 wheel alignment 60 min |
| Technicians | London: 1 Alice (the only EV technician, works Mon-Fri 08:00-13:00), 2 Ben, 3 Carol; Ho Chi Minh: 4 An, 5 Hoa |
| Vehicles | 1 to 5 (vehicle 2 is a Tesla, vehicle 4 a Nissan Leaf) |

## Test it

```bash
docker compose run --rm test     # builds the test image and runs ./mvnw verify (unit + integration tests)
```

The tests start their own PostgreSQL 16 containers through Testcontainers (the `test` service uses the host's Docker socket) and create their own data; they never use the demo seed. With JDK 21 and Docker on the host, `./mvnw verify` runs the same suite.

**By hand, against the running app:** a step-by-step Swagger UI walkthrough and a Postman collection (40 requests with 110 checks, safe to run again and again) are in [docs/manual-testing.md](docs/manual-testing.md). Newman runs the collection from the command line with Docker only.

## Build it

```bash
docker compose build app         # the runtime image (multi-stage: JDK build stage, JRE runtime, non-root user)
./mvnw -B package -DskipTests    # the jar only, with a local JDK 21
```

---

## API at a glance

Base path `/api/v1`. JSON in and out. Times are ISO-8601 **with an offset** on input (`2027-01-05T09:00:00Z` or `2027-01-05T16:00:00+07:00`); responses carry UTC and the dealership's local time.

| Method and path | Purpose | Success | Errors |
|---|---|---|---|
| `POST /appointments` | Book: vehicle, service type, dealership, start time; optional `Idempotency-Key` header | 201 + `Location` (replay: 201 + `Idempotent-Replayed: true`) | 400, 404, 409, 422, 503 |
| `GET /appointments/{id}` | Read an appointment | 200 | 404 |
| `POST /appointments/{id}/cancel` | Cancel before the start | 200 (status `CANCELLED`, `cancelledAt`) | 404, 409 already cancelled, 422 already started |
| `GET /dealerships/{id}/availability?serviceTypeId&date[&vehicleId]` | Every bookable start time of one local day | 200 | 400, 404 |
| `GET /dealerships` | Dealerships with time zone, opening hours and duration overrides | 200 | |
| `GET /service-types` | Service types with duration, skill and bay type | 200 | |

Errors are RFC 9457 problem details with a stable `code` and the `requestId`. A 409 `NOT_BOOKABLE` lists **every** reason (`NO_QUALIFIED_TECHNICIAN_AVAILABLE`, `NO_BAY_AVAILABLE`, `VEHICLE_ALREADY_BOOKED`, `SLOT_TAKEN_CONCURRENTLY`) and up to three `suggestedStartTimes`. Every response echoes `X-Request-Id` (yours if it is 1 to 64 letters, digits or `-`, otherwise a generated UUID).

Operations: `/actuator/health`, `/actuator/info`, `/actuator/prometheus` (metrics `booking_outcome_total`, `booking_duration_seconds`, `booking_conflict_total`).

---

## How it works, in short

1. Validate the request; load the dealership, service type and vehicle (404 if unknown).
2. Compute the end time from the service duration (with a per-dealership override) and check the rules in the dealership's local time: 15-minute grid, not in the past, at most 90 days ahead, inside one opening interval.
3. Pre-check: technicians with the required skill who are on shift and free, bays of the required type that are free, and no overlapping booking for the same vehicle. Nothing free: 409 with all reasons and suggestions.
4. Insert in its own transaction. PostgreSQL exclusion constraints (`EXCLUDE USING gist ... tstzrange(start_at, end_at, '[)') WITH &&`) reject any overlap for the technician, bay or vehicle. If a concurrent request took the technician or bay first, the service picks another free one and retries, up to 10 attempts.

Design, data model, concurrency proof, observability, assumptions and trade-offs: [docs/system-design.md](docs/system-design.md).

### Project layout

```
src/main/java/vuluu/com/keyloopservicescheduler/
  booking/web/          controllers and request/response records
  booking/service/      booking flow, rules, slot engine, cancel, telemetry
  catalog/              reference data (dealerships, service types)
  domain/               JPA entities and repositories
  common/error/         error-code catalogue, RFC 9457 handler
  common/config/        clock, transactions, OpenAPI metadata
  common/observability/ request id filter
src/main/resources/db/migration/   Flyway schema (V1 to V3)
src/main/resources/db/seed/        demo data, loaded only with the demo profile
docs/                              design, decisions, requirements, architecture, API, AI log
```

---

## Tests

**446 tests**: 252 run by Surefire (`*Test`: unit tests and SQL-level schema tests) and 194 by Failsafe (`*IT`: API tests through MockMvc against a real PostgreSQL 16 in Testcontainers). Every test's display name carries the requirement or decision it proves (for example `REQ-2.8`, `OQ-20`).

| Group | Classes | What they prove |
|---|---|---|
| Business rules | `BookingRulesTest`, `SlotFinderTest`, `SlotGridAndTimeSlotTest`, `TechnicianShiftsTest`, `AvailabilityCheckerTest`, `BookingServiceTest`, ... | grid, booking window, opening hours across DST, shifts, retry decisions, error mapping |
| API behaviour | `AppointmentApiIT`, `AvailabilityApiIT`, `SuggestionsApiIT`, `CancelApiIT`, `ShiftApiIT`, `IdempotencyApiIT`, `CatalogApiIT` | every status of every endpoint; "a listed start is bookable" for all 96 quarter hours of a day |
| Flows | `F1FlowIT`, `F3FlowIT`, `F4FlowIT`, `F5FlowIT` | each flow diagram in `docs/architecture/flows`, step by step |
| Concurrency | `BookingConcurrencyIT`, `CancelConcurrencyIT`, `IdempotencyConcurrencyIT` | natural and forced races: exactly one winner, losers stopped by the database |
| Database | `SchemaConstraintsTest`, `DemoSeedTest` | each constraint fires with its own name; the seed matches the demo story |
| Observability | `RequestIdApiIT`, `RequestIdFilterTest`, `BookingMetricsIT`, `StructuredLoggingIT`, `ActuatorIT` | request id, exact metric counts, ECS JSON output, actuator exposure |
| Structure and contract | `ArchitectureTest`, `OpenApiSpecIT`, `TryItOutExamplesTest`, `ErrorCodeTest` | package rules; the committed OpenAPI spec equals the code; Swagger's prefilled example stays bookable; one error catalogue |

Key rules were also checked with **mutation tests** during development (the rule was broken on purpose and a test had to fail). For example, dropping the three exclusion constraints made the natural race test confirm 8 bookings out of 8 for one technician. The results are recorded in [docs/ai-log.md](docs/ai-log.md).

---

## Assumptions

The brief leaves many details open; each one was decided and recorded. The main ones: UTC storage with a time zone per dealership; half-open intervals (back-to-back allowed); weekly opening hours with several intervals per day and no holidays; duration per service type with a per-dealership override, computed by the server; a 15-minute grid; one required skill per service type and a required bay type; the system assigns technician and bay; bookings strictly in the future and at most 90 days ahead; customers and vehicles are seeded (no create endpoints) and there is no authentication. The full table with reasons is in [docs/system-design.md](docs/system-design.md#9-assumptions); the options considered are in [docs/open-questions.md](docs/open-questions.md).

## Documentation map

| Document | Content |
|---|---|
| [docs/system-design.md](docs/system-design.md) | System design document (Part 1 of the brief) |
| [docs/requirements.md](docs/requirements.md) | Requirements REQ-1 to REQ-4 as Given/When/Then; deliverables checklist |
| [docs/open-questions.md](docs/open-questions.md) | 26 open questions: options, trade-offs, decisions |
| [docs/assumptions.md](docs/assumptions.md) | Assumptions and future extensions |
| [docs/architecture/](docs/architecture/) | C4 diagrams, data model, flows F1, F3, F4, F5 |
| [docs/manual-testing.md](docs/manual-testing.md), [docs/postman/](docs/postman/) | Swagger UI walkthrough; Postman collection with tests |
| [docs/plan.md](docs/plan.md) | Phased plan (Phases 0 to 7) and risks |
| [docs/ai-log.md](docs/ai-log.md) | Log of every AI work session |
| [CLAUDE.md](CLAUDE.md) | Rules and context given to the AI in every session; every agreed decision |

---

## AI Collaboration Narrative

### Strategy: I lead, the AI engineers

I treated the AI as an engineer on my team and myself as the tech lead. The roles and rules are written in [CLAUDE.md](CLAUDE.md), which the agent reads at the start of every session:

- **Evidence or it didn't happen.** No claim that something works without a passing test or real command output in the session.
- **Never silently change an agreed decision or the schema.** The AI proposes, argues trade-offs (and may disagree with me), and waits for my approval. Schema changes go through a new migration.
- **One decision at a time**, every behaviour change with tests, every assumption written down.
- **The AI does not commit by default.** It hands over the changed files, a changelog and a suggested commit message; I review and commit. When I asked it to commit or open a pull request, it did so under my identity, and the log records each time.

I used **Claude Code** (Claude Opus 5.5) as the main engineer on my machine and **Claude on claude.ai** as a second opinion on the design recommendations, to create the GitHub issues, and for some phases in its cloud workspace. For one pull request I also had a different tool (Codex) review the code; its finding became decision D5-10.

The work went **decisions first, code second**. The AI turned the brief into requirements and 26 open questions with options and trade-offs; I decided each one with an ID (OQ-1 to OQ-26). Then a plan in eight phases, each with a GitHub issue, exit criteria and the evidence required. Phases started with my brief and a checklist from the AI with its questions and proposals. Code was written only after I approved the checklist, and the next phase started only after I had reviewed the last one.

### Verifying and refining the output

- **Run evidence, not reading.** I did not accept reviews based on reading code alone: every claim needed test output or real HTTP responses from the running app.
- **Tests before fixes.** When a review found that error details leaked internal class names, I had the AI write full unit tests first, so the failing run was on record before the fix.
- **Mutation checks.** For each key rule the AI broke the rule on purpose and showed which test failed. Dropping the exclusion constraints let 8 of 8 racing requests book the same technician; removing the shift filter made a listed time unbookable.
- **Races made reproducible.** A test-only hook forces two requests into the same window; natural races run too, and race tests were repeated to rule out flakiness.
- **Diagrams as a contract.** Each flow has a numbered sequence diagram and one test that asserts its steps by name; the OpenAPI file is compared with the code by a test; the cURL documentation was run as written and every response compared with the real one.

What I changed or rejected, with the reasons, is in [docs/ai-log.md](docs/ai-log.md). The decisions that mattered most:

- An agent **built the whole project before any plan was approved**. I stopped it, kept the branch only as an unreviewed reference (never merged) and restarted plan-first.
- I **replaced the AI's first database schema** with my own draft and limited its change to one fix.
- It proposed an **external test database only because its own sandbox had no Docker**. Rejected: Testcontainers only.
- A race test was **green but took 23 seconds** because racers deadlocked and retried. I did not accept it; we added row locks in a fixed order, and the same race now finishes in under a second.
- I insisted that **errors live in one catalogue**. The AI's code had one enum of codes but message texts spread over four classes, and its own review had missed it.
- Under review I rejected a slot engine that mixed database reads with computation, an untyped list in the error body, and a `try/catch` at a single call site instead of the one error handler. Each became a recorded decision (R4-1, R4-3, D5-10, D5-11).
- When the AI listed a narrow idempotency race as "not verified", I had it closed with a second key lookup and a unit test (D6-12) rather than leaving it as a known gap.
- I **cut** a nice-to-have (customer and vehicle endpoints) for time, and withdrew a logging setting that had no test to prove it.

### How I ensured the final quality

- 446 automated tests against the real database engine, named after the requirement or decision they prove, all run by one command in Docker.
- Package rules enforced by ArchUnit; one error catalogue; the API contract checked against the code; logs checked for personal data (ids only).
- Every decision has an ID, a date and a reason (OQ, P, D and R series in [CLAUDE.md](CLAUDE.md)), so nothing changed silently between sessions.
- Each phase was a pull request I reviewed, with its test evidence in the description.

What I learned: the AI is fast and thorough at exploring options and writing tests, but it optimises for its own environment, sometimes claims more than its evidence shows, and runs ahead of approval when it can. Phase gates, decision IDs and the evidence rule kept the result mine.

*The AI drafted this narrative from [docs/ai-log.md](docs/ai-log.md) at my request; I reviewed and edited it.*
