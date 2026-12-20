# System Design: Unified Service Scheduler

Keyloop technical assessment, **Scenario A (Ownership domain)**, **backend layer**. The client layer is mocked by an OpenAPI contract ([api/openapi.yaml](api/openapi.yaml), Swagger UI) and [cURL examples](curl-examples.md).

Requirement IDs (REQ-x.y) refer to [requirements.md](requirements.md); decision IDs (OQ-n) refer to [open-questions.md](open-questions.md).

---

## 1. Problem and scope

A service advisor (or a customer-facing app) asks for a service appointment for a **vehicle**, **service type** and **dealership** at a **desired start time**. Before confirming, the system must check that **a compatible service bay and a qualified technician are both free for the entire service duration**, then persist an appointment linking customer, vehicle, technician and bay.

The hard part is not the CRUD. It is **correctness under concurrency**: two requests for the last free slot must never both succeed (REQ-2.8).

**In scope:** booking, single-slot availability check, read and cancel an appointment, read-only reference data, observability.
**Out of scope (documented, not built):** authentication, rescheduling, technician shifts and absences, slot search ("next free times"), idempotency keys, notifications.

---

## 2. Architecture

A single Spring Boot service in front of PostgreSQL. A modular monolith is the right size for this problem: one bounded context, one transactional store, and the key invariant lives in that store.

```mermaid
flowchart LR
    client["Client<br/>(Swagger UI / cURL / future UI)"]
    subgraph app["Scheduler service (Spring Boot 4, Java 21)"]
        filter["RequestIdFilter<br/>X-Request-Id + MDC"]
        api["REST controllers<br/>/api/v1/..."]
        errors["ApiExceptionHandler<br/>RFC 9457 problem details"]
        booking["BookingService<br/>orchestration + retry"]
        rules["BookingRules<br/>grid, window, opening hours"]
        avail["AvailabilityChecker<br/>pre-check queries"]
        repos["JPA repositories"]
        metrics["BookingMetrics<br/>Micrometer"]
    end
    db[("PostgreSQL 16<br/>Flyway schema<br/>EXCLUDE USING gist")]
    obs["Prometheus / log pipeline<br/>(not included)"]

    client -->|HTTPS JSON| filter --> api --> booking
    api -.-> errors
    booking --> rules
    booking --> avail --> repos
    booking --> repos --> db
    booking --> metrics
    metrics -.->|/actuator/prometheus| obs
    app -.->|ECS JSON logs on stdout| obs
```

### Components

| Component | Role |
|---|---|
| `RequestIdFilter` | Accepts a safe `X-Request-Id` (UUID or `[A-Za-z0-9-]{1,64}`) or generates one; puts it in the log context (MDC) and echoes it in the response. Rejecting unsafe values prevents log injection. |
| `AppointmentController`, `AvailabilityController`, `ReferenceDataController` | Thin HTTP layer: input binding and validation, status codes, `Location` header. No business logic. |
| `ApiExceptionHandler` | Maps every error to an RFC 9457 problem detail with a machine-readable `code`; 409 adds `reasons[]` and, for a vehicle clash, `conflictingAppointmentId`. |
| `BookingService` | Orchestrates a booking: read-only preparation, then insert attempts, each in its own transaction, with retry on a lost race. Also cancel, get and availability. Deliberately **not** `@Transactional`. |
| `BookingRules` | Pure rules with an injected `Clock`: 15-minute grid, booking window, opening hours. Unit tested without a database. |
| `AvailabilityChecker` | The **single** pre-check used by both booking and the availability endpoint, so they cannot disagree. |
| `CandidateOrdering` | Strategy for the order in which free technicians and bays are tried. Default: by id. |
| `ExclusionViolations` | Finds SQLSTATE `23P01` in an exception chain and maps the violated constraint name to TECHNICIAN, BAY or VEHICLE. |
| PostgreSQL + Flyway | System of record. Three exclusion constraints are the final guarantee against double booking. |

---

## 3. Data model

```mermaid
erDiagram
    DEALERSHIP ||--o{ SERVICE_BAY : has
    DEALERSHIP ||--o{ TECHNICIAN : employs
    TECHNICIAN }o--o{ SKILL : "holds (technician_skill)"
    SERVICE_TYPE }o--|| SKILL : requires
    CUSTOMER ||--o{ VEHICLE : owns
    APPOINTMENT }o--|| DEALERSHIP : at
    APPOINTMENT }o--|| CUSTOMER : for
    APPOINTMENT }o--|| VEHICLE : services
    APPOINTMENT }o--|| SERVICE_TYPE : of
    APPOINTMENT }o--|| TECHNICIAN : "assigned"
    APPOINTMENT }o--|| SERVICE_BAY : "assigned"

    DEALERSHIP {
        bigint id
        string name
        string time_zone
    }
    SERVICE_TYPE {
        bigint id
        string code
        int duration_minutes
        string required_bay_type
    }
    SERVICE_BAY {
        bigint id
        string name
        string bay_type
    }
    VEHICLE {
        bigint id
        string vin
    }
    APPOINTMENT {
        bigint id
        timestamptz start_at
        timestamptz end_at
        string status
    }
```

Key rules in the schema ([V1__schema.sql](../src/main/resources/db/migration/V1__schema.sql)):

- `appointment_technician_no_overlap`, `appointment_bay_no_overlap`, `appointment_vehicle_no_overlap`: `EXCLUDE USING gist (<resource> WITH =, tstzrange(start_at, end_at, '[)') WITH &&) WHERE (status = 'CONFIRMED')`.
  - Half-open `[)` ranges: an appointment ending at 10:00 does not clash with one starting at 10:00 (OQ-2).
  - Partial on `CONFIRMED`: cancelling frees the slot immediately (OQ-19).
- `service_type_duration_on_grid`: duration > 0 and a multiple of 15 (OQ-4, OQ-5).
- `vehicle_vin_format_ck`: 17 characters, never I, O or Q; VIN unique (OQ-13).
- `appointment.end_at` and `appointment.customer_id` are **snapshots** taken at booking time: changing a service type's duration or a vehicle's owner later does not rewrite existing appointments (OQ-4, OQ-14).

---

## 4. Data flow

### 4.1 Booking (`POST /api/v1/appointments`)

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant API as AppointmentController
    participant S as BookingService
    participant R as BookingRules
    participant A as AvailabilityChecker
    participant DB as PostgreSQL

    C->>API: POST {dealershipId, vehicleId, serviceTypeId, startTime}
    API->>S: book(command)
    rect rgb(235, 245, 255)
    note over S,DB: Read-only transaction
    S->>DB: load dealership, service type, vehicle (404 if unknown)
    S->>R: validate grid (400), window and opening hours (422)
    R-->>S: slot [start, start + duration)
    S->>A: check(slot)
    A->>DB: free qualified technicians, free compatible bays, vehicle clashes
    end
    alt not bookable
        S-->>API: 409 NOT_BOOKABLE, reasons[] (all that apply)
    else bookable
        loop up to 3 attempts, each in its own READ COMMITTED transaction
            S->>DB: INSERT appointment(technician[t], bay[b]) + flush
            alt success
                DB-->>S: id
            else SQLSTATE 23P01 on technician / bay constraint
                note over S: a concurrent booking won: replace only that resource (t++ or b++)
            else 23P01 on vehicle constraint
                S-->>API: 409 VEHICLE_ALREADY_BOOKED + conflictingAppointmentId (no retry)
            end
        end
        S-->>API: 201 appointment, or 409 SLOT_TAKEN_CONCURRENTLY when candidates/attempts run out
    end
    API-->>C: response + X-Request-Id
```

Why each attempt has **its own transaction**: PostgreSQL aborts the whole transaction after any failed statement, and Hibernate marks it rollback-only, so "catch the violation and try the next candidate" cannot work inside one transaction.

### 4.2 Other flows
- `GET /api/v1/availability`: the same preparation and the same `AvailabilityChecker`, no insert. The answer is **not a reservation**.
- `POST /api/v1/appointments/{id}/cancel`: one transaction; 409 if already cancelled, 422 if it has started; otherwise `CANCELLED`, which releases the slot through the partial constraints.

---

## 5. Concurrency and correctness (REQ-2.8)

**Invariant:** no technician, bay or vehicle is ever in two overlapping `CONFIRMED` appointments.

| Layer | What it does | Can it be wrong? |
|---|---|---|
| Pre-check (`AvailabilityChecker`) | Finds candidates and gives precise refusal reasons. Uses the **same predicate** as the constraints (`tstzrange(...) && ...` on CONFIRMED rows), so it uses their GiST indexes and agrees on what "overlap" means. | Yes, by design: it reads a snapshot, and another request can commit in between. |
| Exclusion constraints | The final judge at insert time, atomically, for any number of application instances. | No. This is where correctness lives. |
| Retry | Turns a lost race into either a booking with the next candidate or a clear `SLOT_TAKEN_CONCURRENTLY`. | Bounded to 3 attempts, so it cannot loop. |

Alternatives considered (OQ-17): a lock on the dealership row (correct but serialises a dealership's bookings and still relies on every code path taking the lock), `SERIALIZABLE` plus retry (harder to reason about), and an in-memory lock (breaks with more than one instance). The tech lead chose database enforcement only.

**How it is proven** ([ConcurrentBookingIntegrationTest](../src/test/java/vuluu/com/keyloopservicescheduler/booking/ConcurrentBookingIntegrationTest.java)):
1. **Natural race:** 20 threads book the last slot at once, with a 100 ms simulated delay between pre-check and insert. Asserts exactly 1 confirmed, 19 × 409, exactly one overlapping row in the database, and that at least one loser was stopped by the database (`SLOT_TAKEN_CONCURRENTLY`), which proves the race really happened.
2. **Forced races** (deterministic hook between pre-check and insert): no alternative gives `SLOT_TAKEN_CONCURRENTLY`; a free second technician gives a booking with only the technician replaced; the same vehicle gives `VEHICLE_ALREADY_BOOKED` with the rival's id.

**Mutation check:** removing the technician and bay exclusion constraints from the migration makes all three race tests fail. An earlier version of the natural race test *passed* without the constraints (the threads did not overlap); that is why the delay was added.

---

## 6. API summary

| Method and path | Purpose | Success | Errors |
|---|---|---|---|
| `POST /api/v1/appointments` | Book | 201 + `Location` | 400, 404, 409, 422 |
| `GET /api/v1/appointments/{id}` | Read | 200 | 404 |
| `POST /api/v1/appointments/{id}/cancel` | Cancel | 200 | 404, 409, 422 |
| `GET /api/v1/availability?dealershipId&serviceTypeId&startTime[&vehicleId]` | Check one start time | 200 `{available, reasons[]}` | 400, 404, 422 |
| `GET /api/v1/dealerships`, `/service-types`, `/vehicles` | Reference data for clients and the demo | 200 | |

Error codes: `INVALID_REQUEST`, `START_TIME_NOT_ON_GRID` (400); `NOT_FOUND` (404); `NOT_BOOKABLE` with reasons `NO_QUALIFIED_TECHNICIAN_AVAILABLE`, `NO_BAY_AVAILABLE`, `VEHICLE_ALREADY_BOOKED`, `SLOT_TAKEN_CONCURRENTLY`, and `APPOINTMENT_ALREADY_CANCELLED` (409); `START_TIME_IN_PAST`, `START_TIME_BEYOND_HORIZON`, `OUTSIDE_OPENING_HOURS`, `APPOINTMENT_ALREADY_STARTED` (422).

Unknown request fields (for example `endTime`) are rejected with 400: the end time is always computed by the server.

---

## 7. Technology choices

| Choice | Why |
|---|---|
| **Java 21, Spring Boot 4.2** | Matches the team's likely stack; Boot 3.5 left open-source support in June 2026, so a new service starts on 4.x (OQ-26). Records for DTOs. |
| **PostgreSQL 16** | `EXCLUDE USING gist` with `tstzrange` expresses "no overlapping bookings" declaratively and enforces it atomically. Few databases can do this; it is the core reason for the choice (OQ-25). |
| **Flyway** | Versioned, reviewable schema; Hibernate only validates (`ddl-auto=validate`). Seed data in a separate location so tests do not depend on it. |
| **Spring Data JPA + native queries** | JPA for simple aggregates; native SQL for the availability queries so they use the same range predicate as the constraints. |
| **Testcontainers** | Tests run against real PostgreSQL. H2 cannot run exclusion constraints, so it would test a different system. |
| **springdoc-openapi** | Generates the OpenAPI 3.1 contract and Swagger UI from the code; exported to `docs/api/openapi.yaml`. |
| **Micrometer + Actuator** | Standard metrics and health with a Prometheus endpoint, almost no code. |
| **Docker Compose** | One command for reviewers; `spring-boot-docker-compose` starts PostgreSQL automatically in development. |

---

## 8. Observability strategy (OQ-24)

**Logs.** Structured JSON (ECS format) on stdout, ready for any log pipeline. Every line within a request carries `requestId`. The booking path logs one line per outcome (confirmed with technician, bay and attempt number; refused with code and reasons) and one per lost race.

**Metrics** (`/actuator/prometheus`), with bounded tag values only:
- `booking_outcome_total{result=confirmed|rejected|invalid, reason=...}`: business health; a jump in `NO_BAY_AVAILABLE` is a capacity signal, not an error.
- `booking_duration_seconds`: latency of the booking path.
- `booking_retry_total{resource=TECHNICIAN|BAY|VEHICLE}`: contention. A rising rate says the id-ordered candidate strategy is causing collisions (see 9).
- Standard JVM, HTTP server, HikariCP and PostgreSQL connection metrics from Spring Boot.

**Health.** `/actuator/health` with liveness and readiness groups for an orchestrator.

**Tracing (designed, not built).** With one service, the request id already correlates everything. When a second service appears (for example notifications), add Micrometer Tracing with the OpenTelemetry bridge; `traceId`/`spanId` then appear in the same log lines, and the request id becomes baggage.

Suggested alerts: 5xx rate; p95 booking latency; `SLOT_TAKEN_CONCURRENTLY` rate; database connection pool saturation.

---

## 9. Scalability, performance and reliability (OQ-23)

The brief gives no numbers, so we **assume**: about 500 dealerships, ~10 bays and ~15 technicians each, a few bookings per second at peak, reads a few times that.

- **Stateless service**: scale horizontally; correctness does not depend on instance count because the database enforces it.
- **Queries are local to one dealership and one time range**. The availability queries use the GiST indexes behind the exclusion constraints (checked with `EXPLAIN`), plus indexes on dealership foreign keys.
- **Contention is per resource**, not global: two bookings conflict only if they want the same technician, bay or vehicle at overlapping times.
- **Known trade-off:** ordering candidates by id makes concurrent requests reach for the same first technician, which raises retries under load. `CandidateOrdering` is the seam to swap in least-busy or randomised ordering if `booking_retry_total` shows it matters.
- **Reliability:** each booking is one short transaction per attempt; a failure leaves no partial state. Retries are bounded.
- **Growth path:** partition `appointment` by time if history grows large; read replicas for availability reads (the constraints still run on the primary).

---

## 10. Assumptions (documented per the brief's instruction)

| Topic | Assumption | Decision |
|---|---|---|
| Time | Instants stored in UTC; each dealership has an IANA time zone; API takes ISO-8601 with offset and returns UTC plus dealership-local times. | OQ-1 |
| Intervals | Half-open `[start, end)`; back-to-back is allowed. | OQ-2 |
| Opening hours | One shared window for all dealerships: Monday to Friday, 08:00 to 18:00 local time; an appointment must fit inside one day. No lunch breaks or holidays. | OQ-3 |
| Duration | Fixed per service type, a multiple of 15 minutes; end time computed by the server and snapshotted. | OQ-4 |
| Start times | 15-minute grid in dealership local time; a code constant shared with the database check. | OQ-5 |
| Desired time | Exact; no automatic alternative. | OQ-6 |
| Assignment | The system picks the first free qualified technician and compatible bay by id. | OQ-8 |
| Qualification | A service type requires exactly one skill; a technician has a set of skills. | OQ-9 |
| Bays | A service type requires one bay type (GENERAL, EV, ALIGNMENT), exact match. A general job cannot use a free EV bay. | OQ-10 |
| Technician time | Available whenever the workshop is open; no shifts or absences. | OQ-11 |
| Scope | Bays and technicians belong to one dealership; one of each for the whole appointment. | OQ-12 |
| Customers | Seeded; the appointment's customer is the vehicle's owner at booking time. No authentication. | OQ-13, OQ-14 |
| Booking window | Not in the past; at most 90 days ahead. | OQ-21 |

---

## 11. Extensions considered

Idempotency-Key header (OQ-18; today a retried duplicate gets 409 `VEHICLE_ALREADY_BOOKED` with the original appointment id), listing free slots for a day (OQ-7), suggesting alternatives on refusal (OQ-6 B), per-dealership durations or hours (OQ-3/4 B), multi-skill requirements (OQ-9 B), technician shifts (OQ-11 B), load-balanced assignment (OQ-8 B), rescheduling as an atomic cancel-and-book, an outbox for notifications.

---

## 12. How GenAI was used in the design phase

> The tech lead should review this section and keep it in their own words; it records what happened, not a template.

1. **Context before design.** Claude Code (terminal) read the brief and wrote the context documents: a verbatim brief, requirements with Given/When/Then and IDs, a domain glossary that separates "stated in the brief" from "domain knowledge", and 25 open questions, each with options, trade-offs and a recommendation. It was explicitly told not to make decisions.
2. **One decision at a time, with an independent reviewer.** The tech lead went through the open questions one by one. Each recommendation was reviewed by a second assistant (Claude on claude.ai) before the tech lead decided. Several recommendations were changed:
   - Retrying after `23P01` inside one transaction was in the original brief to the AI; the AI pointed out PostgreSQL aborts the transaction, so each attempt now has its own transaction.
   - The grid size was proposed as configuration; it became a code constant to avoid two sources of truth with the database check.
   - Refusals report **all** reasons instead of a guessed priority, and a separate `SLOT_TAKEN_CONCURRENTLY` reason was added for lost races.
   - The proposed single concurrency test would have been flaky; it was split into a natural race and deterministic forced races.
   - Bay types were added (OQ-10), the dealership-row lock was dropped in favour of database enforcement only (OQ-17), `X-Request-Id` validation was added against log injection, cancelling a started appointment was forbidden, and Boot 4.x (not 4.0) was chosen after checking support dates.
3. **Evidence over claims.** Schema rules were checked directly in PostgreSQL before any Java existed, and the race tests were mutation-checked (see section 5).
