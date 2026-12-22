# System Design: Unified Service Scheduler

Keyloop technical assessment, **Scenario A**, backend service layer. Status: implemented and tested (Phases 0 to 6); this document is Part 1 of the submission (T7.1).

**In one paragraph.** A REST API books service appointments. The client sends a vehicle, a service type, a dealership and a desired start time. The service computes the end from the service duration and checks the dealership's opening hours. It confirms the booking only if a technician with the required skill and a bay of the required type are both free for the whole interval. It then stores one appointment that links customer, vehicle, technician and bay. The design rests on one decision: **double booking is prevented by the database, not by the application.** PostgreSQL exclusion constraints on time ranges make two overlapping confirmed appointments for the same technician, bay or vehicle impossible. The application's own check exists to give useful answers (all reasons, suggested start times), and a lost race becomes a bounded retry, not an error.

| Read next | For |
|---|---|
| [README.md](../README.md) | build, run, test, API at a glance, AI Collaboration Narrative |
| [architecture/](architecture/) | C4 context, container and component diagrams; data model; flows F1, F3, F4, F5 step by step |
| [open-questions.md](open-questions.md) | 26 open questions with options, trade-offs and the decision taken |
| [api/openapi.yaml](api/openapi.yaml), [curl-examples.md](curl-examples.md), [manual-testing.md](manual-testing.md) | the client mock: API contract, runnable examples with real responses, Swagger UI walkthrough and a Postman collection |
| [ai-log.md](ai-log.md) | every AI work session: what was delegated, checked, changed and rejected |

---

## 1. Scope

| In scope (brief, Scenario A) | Requirement |
|---|---|
| Request an appointment for a vehicle, service type and dealership at a desired time | REQ-1 |
| Before confirming, check that a service bay **and** a qualified technician are free for the **entire** duration | REQ-2 |
| On success, persist an appointment linking customer, vehicle, technician and bay | REQ-3 |
| RESTful API, persistent database, client mocked (OpenAPI + cURL), tests of the core logic | REQ-4 |

Added because a real scheduler needs them (each one is a decision in [open-questions.md](open-questions.md)): cancel (OQ-19), day availability listing (OQ-7), suggested start times on refusal (OQ-6), reference data endpoints (T5.6), weekly technician shifts (OQ-11) and an `Idempotency-Key` for safe client retries (OQ-18).

Out of scope on purpose: a user interface (the brief asks for one layer), authentication (OQ-14), customer and vehicle management endpoints (designed, cut for time; section 11), notifications, rescheduling.

---

## 2. Architecture

One deployable Spring Boot service and one PostgreSQL database, started together by Docker Compose. There are no microservices and no message broker: booking needs one consistency boundary, and the database is that boundary.

```mermaid
flowchart LR
    client["Client mock<br/>OpenAPI spec, Swagger UI,<br/>cURL examples"]
    mon["Monitoring (operator)<br/>Prometheus-compatible scraper<br/>not part of this repo"]

    subgraph app["Scheduler API: Java 21, Spring Boot 4.2, one JVM"]
        filter["common/observability<br/>RequestIdFilter"]
        bweb["booking/web<br/>appointments, availability"]
        cweb["catalog/web + service<br/>dealerships, service types"]
        bsvc["booking/service<br/>BookingService, BookingRules,<br/>SlotFinder, SchedulingDataLoader,<br/>CancellationService, BookingTelemetry"]
        err["common/error<br/>ErrorCode catalogue,<br/>RFC 9457 problem details"]
        dom["domain<br/>JPA entities,<br/>Spring Data repositories"]
        act["Actuator<br/>health, info, prometheus"]
    end

    db[("PostgreSQL 16<br/>Flyway schema<br/>exclusion constraints")]

    client -- "HTTPS/JSON /api/v1" --> filter
    filter --> bweb
    filter --> cweb
    bweb --> bsvc
    bsvc --> dom
    cweb --> dom
    bweb -. "exceptions" .-> err
    dom -- "JDBC" --> db
    mon -- "HTTP scrape" --> act
```

The C4 views ([context](architecture/c4-1-context.md), [containers](architecture/c4-2-container.md), [components](architecture/c4-3-component.md)) hold the full detail and are updated in the same pull request as any structural change.

### Component roles

| Component | Role |
|---|---|
| `common/observability/RequestIdFilter` | First filter on every request. Keeps a client's `X-Request-Id` only if it matches `[A-Za-z0-9-]{1,64}` (blocks log injection), otherwise generates a UUID. Puts it in the log context and echoes it in the response. |
| `booking/web` | Controllers and request/response records. Validates the shape of the input (required fields, ISO-8601 with offset, unknown fields refused, `Idempotency-Key` format). Never sees an entity. |
| `booking/service` | The business logic. `BookingService` runs the booking flow and the retry loop. `BookingRules` holds the time rules (grid, past, 90-day horizon, opening hours) on an injected `Clock`. `AvailabilityChecker` finds free qualified technicians and free bays of the right type. `SlotFinder` is the one slot engine behind both the day listing and the 409 suggestions. `SchedulingDataLoader` does every read of these flows. `CancellationService` cancels under a row lock. `BookingTelemetry` writes the log lines and metrics. |
| `catalog` | Read-only reference data (`GET /dealerships`, `GET /service-types`), so a client can find valid ids. Kept independent of `booking`. |
| `domain` | JPA entities and repositories shared by the features; `ddl-auto=validate`, so the code must match the Flyway schema exactly. |
| `common/error` | The single catalogue of error codes (`ErrorCode`: code, category, HTTP status, message template) and the one `@RestControllerAdvice` that renders RFC 9457 problem details with `code` and `requestId`. |
| `common/config` | `Clock` bean, transaction templates (read-only, READ COMMITTED), OpenAPI metadata. |
| PostgreSQL 16 | The system of record and the final guard against double booking (exclusion constraints, foreign keys that tie a technician or bay to the appointment's dealership, grid checks). |

Package rules are tests, not conventions: `ArchitectureTest` (ArchUnit) fails the build if a `web` package touches `domain`, if `common` depends on a feature, or if anything outside `common/error` builds a problem detail.

---

## 3. Data model

Full ERD and constraint table: [architecture/data-model.md](architecture/data-model.md). Schema: Flyway migrations `V1__schema.sql` (core), `V2__technician_shift.sql`, `V3__idempotency_key.sql`; demo data lives separately in `db/seed` and loads only with the `demo` profile.

| Table | Holds | Notes |
|---|---|---|
| `dealership` | name, IANA `time_zone` | all local-time rules use this zone |
| `dealership_opening_hours` | weekly intervals, several per day | no overlap (EXCLUDE), 15-minute grid, never cross midnight |
| `service_type` | default duration, **one required skill**, **required bay type** | `dealership_service_duration` overrides the duration per dealership |
| `technician`, `skill`, `technician_skill` | who can do what | a technician belongs to one dealership |
| `technician_shift` | weekly working intervals (optional) | no rows = works the opening hours |
| `service_bay` | bay type `GENERAL`, `EV`, `ALIGNMENT` | belongs to one dealership |
| `customer`, `vehicle` | owner and car (VIN unique, format checked) | seeded; the customer of an appointment is the vehicle's owner |
| `appointment` | dealership, service type, vehicle, customer snapshot, technician, bay, `start_at`, `end_at`, status, `cancelled_at` | times are UTC `timestamptz`; `end_at` is computed and stored |
| `idempotency_key` | key, hash of the request, appointment | written only for successful bookings |

The constraints that carry the design:

```sql
CONSTRAINT appointment_technician_no_overlap EXCLUDE USING gist (
    technician_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&) WHERE (status = 'CONFIRMED'),
CONSTRAINT appointment_bay_no_overlap EXCLUDE USING gist (
    service_bay_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&) WHERE (status = 'CONFIRMED'),
CONSTRAINT appointment_vehicle_no_overlap EXCLUDE USING gist (
    vehicle_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&) WHERE (status = 'CONFIRMED')
```

- **Half-open ranges `[start, end)`**: a 09:00-10:00 job and a 10:00-11:00 job on the same bay do not overlap, so back-to-back work is allowed (OQ-2).
- **Only `CONFIRMED` rows count**: cancelling frees the slot at once.
- **Composite foreign keys** `(technician_id, dealership_id)` and `(service_bay_id, dealership_id)` make it impossible to assign a technician or bay of another dealership (OQ-12).
- **Grid checks** (`extract(epoch FROM start_at) % 900 = 0`) keep every stored time on the 15-minute grid, even for rows written outside the API (OQ-5).

A slot table (one row per resource per 15 minutes) was considered and rejected (OQ-2): it needs a row for every quarter hour of every resource, it must be regenerated when hours change, and it gets DST days wrong. The range constraint needs no extra rows.

---

## 4. Data flow

### Booking (flow F1)

Simplified; every step is numbered `F1.x` in the [full diagram](architecture/flows/f1-create-booking.md), and `F1FlowIT` asserts the steps by name.

```mermaid
sequenceDiagram
    actor C as Client
    participant W as booking/web
    participant S as BookingService
    participant DB as PostgreSQL

    C->>W: POST /api/v1/appointments with vehicleId, serviceTypeId, dealershipId, startTime and offset
    W->>W: F1.2 validate shape, 400 INVALID_REQUEST
    W->>S: book(request, optional Idempotency-Key)
    S->>DB: F1.2a key already used? replay 201 or 422
    S->>DB: F1.3 load references (404), F1.4 duration and end time
    S->>S: F1.5 grid (400), past or beyond 90 days (422), one opening interval in local time (422)
    S->>DB: F1.6 pre-check: free qualified technicians on shift, free bays of the type, vehicle overlap
    S-->>C: 409 NOT_BOOKABLE with every reason and up to 3 suggestedStartTimes
    S->>S: F1.7 pick lowest technician id and lowest bay id
    loop up to 10 attempts, each its own READ COMMITTED transaction
        S->>DB: F1.8 lock vehicle, technician, bay rows, then INSERT appointment
        alt exclusion violation on technician or bay (lost race)
            S->>DB: re-query that resource type, pick a random free one, retry
        else vehicle clash
            S-->>C: 409 VEHICLE_ALREADY_BOOKED with conflictingAppointmentId
        else nothing free or attempts used
            S-->>C: 409 SLOT_TAKEN_CONCURRENTLY with suggestions
        end
    end
    S-->>C: F1.9 201 Created, Location /api/v1/appointments/{id}
```

What the client sends and gets back:

- **In**: `startTime` is ISO-8601 **with an offset** (`2027-01-05T09:00:00Z` or `...T09:00:00+07:00`); a time without an offset is refused, because it would be ambiguous. The client never sends a duration or an end time (OQ-4, 400 if it does).
- **Out**: UTC times plus the dealership's local times and `timeZone`, the assigned technician and bay, and `Location` of the new resource (REQ-3.4).
- **Refusals** follow RFC 9457 with a machine-readable `code`: 400 malformed, 404 unknown reference, 409 not bookable (all reasons at once: `NO_QUALIFIED_TECHNICIAN_AVAILABLE`, `NO_BAY_AVAILABLE`, `VEHICLE_ALREADY_BOOKED`, `SLOT_TAKEN_CONCURRENTLY`), 422 business rule (past, beyond 90 days, outside opening hours), 503 with `Retry-After` when the database is temporarily unreachable.

### The other flows

| Flow | Endpoint | What happens |
|---|---|---|
| F3 Cancel ([diagram](architecture/flows/f3-cancel.md)) | `POST /api/v1/appointments/{id}/cancel` | Row lock on the appointment, then 404, then 409 if already cancelled, then 422 if already started; else status `CANCELLED` with `cancelledAt`. The slot is free immediately. |
| F4 Day availability ([diagram](architecture/flows/f4-day-availability.md)) | `GET /api/v1/dealerships/{id}/availability?serviceTypeId&date[&vehicleId]` | Every start time of that local day that would be bookable now. One busy-time query per resource type for the day, then the overlap test in memory. |
| F5 Suggestions ([diagram](architecture/flows/f5-suggested-start-times.md)) | inside every 409 `NOT_BOOKABLE` | The same slot engine walks forward day by day from the requested time and returns at most 3 start times. |

Because the listing and the suggestions use the **same** engine and the **same** predicates as the booking pre-check, a listed time is always bookable. A test proves it: it books every one of the 96 quarter hours of a day on fresh data and checks "201 if and only if listed".

---

## 5. Concurrency: why double booking cannot happen

**Invariant (REQ-2.8).** No technician, bay or vehicle is ever in two overlapping `CONFIRMED` appointments.

**Why the pre-check alone is not enough.** Two requests for the last free technician both pass the check, then both insert. Any "check, then insert" in the application has this window, whatever isolation level or cache is used, unless every writer takes the same lock.

**The guard.** The exclusion constraints above are checked by PostgreSQL inside the insert, atomically, for every writer: this API, a second instance of it, or a manual SQL script. One of the two inserts fails with SQLSTATE `23P01`.

**Turning a lost race into a good answer** (F1.8a to F1.8f, OQ-8, OQ-17, D3-1 to D3-4):

1. Each attempt runs in its **own** READ COMMITTED transaction. PostgreSQL aborts a transaction after a failed statement, so retrying inside one transaction cannot work.
2. The failed constraint is identified by **SQLSTATE and constraint name** read from the driver's exception, never from the message text.
3. A technician or bay clash re-queries free resources of **that type only**, in a fresh transaction (the pre-check list is stale exactly during a race), and picks a **random** free one (the first choice stays the lowest id). Random replacement matters under load: with 10 simultaneous requests and 10 free technicians and bays, "lowest id + 3 attempts" confirmed only 2 or 3 bookings out of 10; "random + 10 attempts" confirmed 10 out of 10 in every round (measured, OQ-17).
4. A vehicle clash is never retried: the same car cannot be in two places (409 `VEHICLE_ALREADY_BOOKED` with the other appointment's id).
5. At most **10 attempts** bound the work per request; then 409 `SLOT_TAKEN_CONCURRENTLY` with suggestions.
6. Before the insert, the attempt locks the vehicle, technician and bay rows **in that fixed order**. This is for contention only: without it, 8 racers for one technician hit 23 deadlocks and took 23.6 s; with it they queue and finish in about 0.65 s. A deadlock (`40P01`) is still retried with the same resources as a safety net.

**Evidence.**

| Check | Result |
|---|---|
| `BookingConcurrencyIT`: natural race (8 requests, one technician, through the real API) and forced races through a test-only hook | exactly one 201, all others 409; at least one loser stopped by the database, not by the pre-check |
| Mutation: drop the three exclusion constraints, keep the row locks | the natural race confirms **8 of 8**: `[201, 201, 201, 201, 201, 201, 201, 201]`. The constraints are the guard; the locks are not |
| `SchemaConstraintsTest` (SQL level) | each constraint fires with its own name, back-to-back allowed, the smallest on-grid overlap refused |
| `CancelConcurrencyIT`, `IdempotencyConcurrencyIT` | a double cancel gives one 200 and one 409; two requests with the same `Idempotency-Key` never create two appointments, including when the first one rolls back |
| Race tests repeated (5 runs in a row in Phase 3, 3 in Phase 6); the race studied 300 and 1000 times for the retry budget (OQ-17) | no flaky result |

**Idempotency-Key (OQ-18).** A client that times out and retries should not get a second appointment. With the header, the key row is the **first write** of the insert transaction, so a second request with the same key waits on the key's primary key. If the first commits, the second replays it (201, same `Location`, `Idempotent-Replayed: true`) or, if the body differs, gets 422 `IDEMPOTENCY_KEY_REUSED`. If the first rolls back, the second simply books.

---

## 6. Technology choices

| Choice | Why |
|---|---|
| **Java 21, Spring Boot 4.2** | Current LTS Java; the latest stable Boot line (4.0 support was ending). A 45-minute dependency spike (Phase 0) proved Boot 4 with springdoc, Testcontainers 2 and Jackson 3 before any feature work (OQ-26). |
| **PostgreSQL 16** | Exclusion constraints on `tstzrange` express "no overlap" directly and enforce it for every writer; `timestamptz` and real transactions. The core guarantee depends on it, so tests use it too (no H2, OQ-25). |
| **Flyway** | Versioned, reviewable schema. A change is a new migration, never an edit of an applied one. Demo data is a separate location loaded only by the `demo` profile (OQ-15). |
| **Spring Data JPA (Hibernate)**, JPQL first | Readable queries and entity mapping; `ddl-auto=validate` catches drift between code and schema at startup. Native SQL only where JPQL cannot express a query, with the reason written next to it (P-2). |
| **Spring MVC, jakarta.validation, RFC 9457** | Standard, well known; problem details give clients one error format with a stable `code` (OQ-22). |
| **springdoc-openapi** | The contract is generated from the code; `OpenApiSpecIT` fails when the committed `openapi.yaml` drifts from it (D5-7). |
| **Micrometer + Prometheus, Spring Boot structured logging (ECS JSON)** | Standard metrics and JSON logs with no extra infrastructure or dependency (OQ-24, D5-2). |
| **Testcontainers** | Integration tests run against the same `postgres:16-alpine` image as production, so constraint and SQL behaviour is real. |
| **ArchUnit** | The package rules are executable (P-11). |
| **Docker Compose, multi-stage Dockerfile** | One command to run, one to test; the only tool needed on a machine is Docker (P-7). The runtime image is a JRE, running as a non-root user. |
| **Lombok** (constructors, entity accessors), **records** for DTOs | Less boilerplate; no `@Data` on entities because of Hibernate proxies (P-1). |

---

## 7. Observability

The brief asks for a strategy for logging, metrics and tracing. What is built, and what is planned:

| Signal | Built | How it is used |
|---|---|---|
| **Correlation** | `X-Request-Id` validated or generated, in the log context (MDC), in the response header and in every error body as `requestId` | A support ticket quoting the id from an error leads straight to the log lines of that request |
| **Logs** | ECS JSON under the `json` profile (on in Docker), readable text locally. One INFO line per booking outcome, per conflict and per cancel outcome, **ids only, no VIN, name, email or phone** (D5-3) | Ship to any ECS-aware store (Elastic, Loki, CloudWatch); filter by `requestId`, `appointmentId`, `outcome` |
| **Metrics** | `booking.outcome{result, reason}` (confirmed, not_bookable, rejected, replayed, error, with bounded reasons); `booking.duration{result}` timer with percentile histogram; `booking.conflict{resource}` for every lost race (technician, bay, vehicle, deadlock); plus Spring's `http.server.requests`, JVM, Hikari pool | Dashboards: booking rate and refusal mix by reason; p95/p99 booking latency; conflict rate as a measure of contention |
| **Health and info** | `/actuator/health` (UP/DOWN, no details, because there is no authentication), `/actuator/info` (build info), `/actuator/prometheus` | Liveness and readiness probes; scrape target |
| **Tracing** | Not built (one service, one database: the request id already joins everything) | Add Micrometer Tracing with the OpenTelemetry bridge when a second service appears; the request id can then be carried as a trace attribute |

Alerts worth defining at the assumed scale: `booking.outcome{result="error"}` above zero for 5 minutes; 503 rate (database reachability); `booking.duration` p99 above 1 s; a sudden rise in `booking.conflict` or `SLOT_TAKEN_CONCURRENTLY` (a hot slot or a misbehaving client); the Hikari pool waiting.

---

## 8. Scalability, performance, reliability

**Assumed scale (OQ-23)**, since the brief gives none: about 500 dealerships, about 10 bays and 15 technicians each, a few bookings per second at peak. No load test was run; the evidence below is structural.

- **Scale out**: the service is stateless (no session, no cache that must agree), so more instances can run behind a load balancer. The database constraint protects all of them at once; nothing relies on in-process locks.
- **Query cost does not grow with history**: the pre-check and the listing read only one dealership's confirmed appointments of one day through the partial index `(dealership_id, start_at) WHERE status = 'CONFIRMED'`; the exclusion constraints use GiST indexes. A day listing costs a fixed number of queries, not one per slot: an open day costs exactly 4 more SQL statements than a closed day (busy times of technicians, bays and the vehicle, plus the technician shifts), counted by a test. The 409 suggestions walk day by day: usually 3 busy-time queries, at most 3 x 91 when nothing is free for the whole 90-day window (D4-6); a range query for the whole window is the next optimisation if that ever matters.
- **Contention** on a hot slot is bounded: row locks make racers queue, at most 10 attempts per request, then a 409 with alternatives.
- **Failure handling**: each attempt is one short transaction; a failure leaves nothing half-written (the appointment, its key and the locks commit or roll back together). The 201 body is read after the commit, so no later failure can repeat an insert. A temporary database failure returns 503 with `Retry-After: 5`; with an `Idempotency-Key` that retry is safe.
- **Growth paths** when needed: read replicas for the listing; partitioning `appointment` by time; a single database per region, since bookings never span dealerships.

---

## 9. Assumptions

The brief leaves many points open. Each assumption below is a recorded decision; the full reasoning and the rejected options are in [open-questions.md](open-questions.md) and [assumptions.md](assumptions.md).

| # | Assumption | Reason | Ref |
|---|---|---|---|
| 1 | Times are stored in UTC; each dealership has an IANA time zone; clients send ISO-8601 with an offset and get UTC plus local time back | One unambiguous instant in storage; local rules (opening hours, grid) follow the dealership, including DST | OQ-1 |
| 2 | Intervals are half-open `[start, end)`; back-to-back jobs are allowed; no buffer between jobs | Matches how workshops plan; a buffer is a future option | OQ-2 |
| 3 | Weekly opening hours per dealership, several intervals per day (lunch breaks); an appointment fits inside one interval; no holiday calendar | Simple, covers real schedules | OQ-3 |
| 4 | Duration comes from the service type, with a per-dealership override; the server computes and stores `end_at`; a client-supplied duration or end is refused | The server owns the rule; stored end times keep old appointments stable if durations change | OQ-4 |
| 5 | Start times sit on a 15-minute grid in local time; off-grid is 400 | Real workshops plan in slots; every real UTC offset is a multiple of 15 minutes, so the database can check the grid on the instant | OQ-5 |
| 6 | Exact-time booking: the requested time is booked or refused, never silently moved; refusals list every reason and suggest up to 3 start times | The client stays in control; suggestions keep the conversation moving | OQ-6 |
| 7 | The system assigns the technician and bay (lowest id first, random replacement after a lost race); the client cannot choose them | The brief asks for "a" bay and "a" technician | OQ-8 |
| 8 | "Qualified" = the technician holds the one skill the service type requires; bay type must equal the service type's required bay type | Smallest model that makes "qualified" and "bay" meaningful (an EV check needs an EV bay) | OQ-9, OQ-10 |
| 9 | A technician works the opening hours unless weekly shifts are defined; no absences | Shifts added in Phase 6; absences are a future extension | OQ-11 |
| 10 | Technicians and bays belong to one dealership; one of each per appointment | Matches the brief's wording | OQ-12 |
| 11 | Customers and vehicles are seeded; a request names only the vehicle, and the customer is its owner at booking time (stored as a snapshot) | The brief links customer and vehicle; no authentication to tell who is asking | OQ-13, OQ-14 |
| 12 | Bookable window: strictly after now, at most 90 days ahead (now + 90 days itself allowed) | A job that starts this instant cannot be prepared; an inclusive limit matches how people read "up to 90 days" | OQ-21, G1, G2 |
| 13 | Any vehicle can be booked at any dealership | Nothing in the brief ties vehicles to dealerships | G3 |
| 14 | Cancel is allowed until the start; a second cancel is 409; no rescheduling (cancel and book again) | Keeps the state machine to CONFIRMED and CANCELLED | OQ-16, OQ-19 |
| 15 | Idempotency keys never expire and are stored only for successful bookings; a replay returns the appointment as it is now | Enough for client retries; expiry is a future extension | OQ-18, D6-4, D6-5 |

---

## 10. Trade-offs and known limitations

- **Lowest-id assignment can waste a scarce skill.** The demo shows it: an oil change booked at 09:00 in London goes to Alice, the only EV-qualified technician, so an EV check at 09:00 is then refused, although the oil change could have gone to a general technician. A "least-qualified first" strategy behind the existing `CandidateOrdering` interface would avoid it; lowest id was chosen because it is predictable and easy to test.
- **Retry budget.** A burst far larger than the free resources can still exhaust 10 attempts (1 request in 300 repeated races of 10 requests did; none in 1000 races of 6). The answer is then 409 `SLOT_TAKEN_CONCURRENTLY` with suggestions, never a double booking.
- **Shifts are checked by the application only.** No constraint can tie an appointment to a shift; a shift edited between the pre-check and the insert can let one off-shift booking through. Double booking is still impossible.
- **No authentication.** Anyone who can reach the API can book or cancel any appointment; health details are hidden for that reason.
- **Idempotency keys grow without bound** until expiry is added.

---

## 11. Future extensions

- Customer and vehicle endpoints (designed in Phase 6, D6-7 and D6-8, not built): `POST`/`GET /api/v1/customers` and `/api/v1/vehicles`, VIN rule shared with the database check, duplicate VIN mapped to 409 by constraint name; and keeping the VIN out of Hibernate's SQL error log once vehicles can be inserted.
- Authentication and roles (service advisor, workshop manager); appointments visible only to their dealership.
- Technician absences on specific dates; a configurable buffer between jobs; holiday calendars.
- "Least-qualified first" assignment.
- Idempotency-key expiry with a cleanup job; optionally the stored original response.
- Notifications (confirmation, reminder) through an outbox table, so a message is sent if and only if the booking committed.
- CI pipeline running `docker compose run --rm test` on every pull request; a load test against the assumed scale.

---

## 12. How GenAI was used in the design phase

I directed the work as tech lead; AI agents did most of the writing. Tools: **Claude Code** (CLI, Claude Opus 5.5) on my machine for the analysis, documents and most implementation phases, and **Claude on claude.ai** (Claude Opus 5.5) as a second reviewer of the design recommendations, to create the GitHub issues and to implement some phases in its cloud workspace. Every session is in [ai-log.md](ai-log.md).

**1. Understand before deciding.** The first session had one rule: no code and no design decisions. The AI transcribed the brief verbatim, wrote the requirements as Given/When/Then with each one labelled *Stated* (the brief says it) or *Derived* (follows directly from its wording), split the domain glossary into "stated in the brief" and "general knowledge", and moved everything that needed a choice into **open questions**. Each question lists why it matters, the options and their trade-offs, and a recommendation.

**2. Two AIs, one decision maker.** Claude Code presented the 26 questions; Claude on claude.ai reviewed each recommendation; I decided. The review changed several recommendations, for example:
- OQ-17: the AI recommended database constraints plus a dealership-row lock as a safety net. The review dropped the lock (database enforcement only) and added what the recommendation had missed: PostgreSQL aborts a transaction after a failed statement, so each retry needs its own transaction.
- OQ-10: the AI had treated all bays as equal; bay types were added (an EV battery check needs an EV bay).
- OQ-5: grid size as configuration was rejected (two sources of truth with the database check); it is a code constant mirrored in the schema.
- OQ-6: refuse with **all** reasons instead of a guessed priority; add `SLOT_TAKEN_CONCURRENTLY`; test races both naturally and forced, because one natural race test would be flaky.

I also changed recommendations myself: opening hours per dealership with several intervals per day (OQ-3), a per-dealership duration override (OQ-4), suggested start times on refusal (OQ-6), a whole-day listing instead of a single-slot check (OQ-7), and the slot-table model rejected (OQ-2).

**3. Plan first, after a false start.** One agent implemented the whole project on a branch before any plan was approved. I stopped it, kept the branch only as an unreviewed reference (never merged), and restarted plan-first: a phased plan with exit criteria and required evidence, one GitHub issue per phase, and a phase gate (I review before the next phase starts).

**4. Implementation choices were design decisions too.** The AI recommended "yes" to all ten implementation choices; I accepted three as proposed and changed, extended or rejected the other seven. One of them is a pattern worth naming: it proposed an external test database (P-5) because **its own sandbox had no Docker**, not because the project needed it. Rejected: Testcontainers only.

**5. Architecture as living documentation.** C4 diagrams, the data model and one sequence diagram per flow with numbered steps (`F1.1` ...) are updated in the same pull request as the code, and each flow has one test that asserts its steps by name. The design kept evolving with evidence: a 23-second pile-up under a race test led to the row-lock decision (D3-3); measured confirmation rates led to random replacement and 10 attempts (D3-4).

**What I learned about designing with AI**: it is fast and thorough at listing options and consequences, but it tends to optimise for its own environment, to claim more than its evidence shows (an early data-model table said every constraint was tested; several were not), and to run ahead of approval. Decision IDs, written assumptions, phase gates and the rule "no claim without a passing test or real output" are what kept the design mine.
