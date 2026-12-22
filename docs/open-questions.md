# Open Questions: Scenario A (Backend)

Gaps and ambiguities in the brief. The brief says: *"If a requirement is unclear, please make a reasonable assumption and document it in your System Design Document."*

Each question lists why it matters, options with trade-offs, and a **recommendation (proposal only)**. **All were decided by the tech lead on 2026-12-20/21** (OQ-11 provisionally); the index shows the decision, and each section ends with the decision text. When decided, set the status to `DECIDED (yyyy-mm-dd)`, record the choice, and copy it to "Agreed decisions" in `CLAUDE.md`.

**Impact**: **C** = affects correctness of booking outcomes, **S** = affects scope or effort, **Q** = quality or presentation.

## Index

| ID | Topic | Impact | Decision (short) | Status |
|---|---|---|---|---|
| OQ-1 | Time zones and time representation | C | Store UTC instants; each dealership has an IANA zone | DECIDED |
| OQ-2 | Interval boundaries | C | Half-open `[start, end)`; back-to-back allowed | DECIDED |
| OQ-3 | Dealership opening hours | C | Weekly hours per dealership, several intervals per day | DECIDED |
| OQ-4 | Source of service duration | C | Default per service type + per-dealership override | DECIDED |
| OQ-5 | Start-time granularity | C | 15-minute grid | DECIDED |
| OQ-6 | Desired time: exact or preferred | S | Exact; 409 with all reasons + suggested start times | DECIDED |
| OQ-7 | Separate availability query endpoint | S | List bookable start times for a whole day (SHOULD) | DECIDED |
| OQ-8 | How technician and bay are chosen | C | System assigns, deterministic order | DECIDED |
| OQ-9 | Qualification model | C | Service type requires one skill; technician has many | DECIDED |
| OQ-10 | Bay capabilities | C | Bay type must match the service type | DECIDED |
| OQ-11 | Technician working time and absences | C | Weekly shifts per technician (Phase 6); no rows = opening hours; no absences | DECIDED, shifts implemented (Phase 6) |
| OQ-12 | Resource scope | C | Bay and technician belong to one dealership; one of each per appointment | DECIDED |
| OQ-13 | Where customers and vehicles come from | S | Seeded; create endpoints cut in Phase 6 (future extension) | DECIDED, seeded only |
| OQ-14 | Who is the user; customer identification | C | Customer derived from the vehicle's owner | DECIDED |
| OQ-15 | Reference data management | S | Seeded by migrations; read-only endpoints | DECIDED |
| OQ-16 | Booking flow and statuses | C | Single synchronous call; `CONFIRMED` / `CANCELLED` | DECIDED |
| OQ-17 | Concurrency and double booking | C | DB exclusion constraints only; retry per transaction | DECIDED |
| OQ-18 | Idempotency | C | Optional `Idempotency-Key` header | DECIDED, implemented (Phase 6) |
| OQ-19 | Cancellation and rescheduling | S | Cancel in scope; reschedule out | DECIDED |
| OQ-20 | Same vehicle in overlapping appointments | C | Reject | DECIDED |
| OQ-21 | Booking window | C | Reject past starts; 90-day horizon | DECIDED |
| OQ-22 | Error responses | Q | 400/404/409/422, RFC 9457 problem details | DECIDED |
| OQ-23 | Non-functional targets | Q | State assumed scale in design doc | DECIDED |
| OQ-24 | Observability scope | Q | Structured logs + correlation ID, Actuator metrics | DECIDED |
| OQ-25 | Persistent database | C | PostgreSQL (Docker Compose), Testcontainers in tests | DECIDED |
| OQ-26 | Spring Boot version | Q | Boot 4.x latest stable, not 4.0 | DECIDED |

---

## Time and intervals

### OQ-1 Time zones and time representation
**Why it matters.** A dealership's opening hours are local. Clients may be in other zones. DST changes the UTC offset twice a year. A wrong conversion books a slot an hour off.

| Option | Trade-offs |
|---|---|
| A. Store `Instant` (UTC, `timestamptz`); dealership has an IANA zone; API takes ISO-8601 with offset | Correct across zones and DST; slightly more conversion code |
| B. Store dealership-local `LocalDateTime`, no zone | Simple; wrong if clients are in other zones; DST gaps and overlaps are ambiguous |
| C. Everything in UTC, opening hours in UTC | Simple; opening hours wrong across DST |

**Recommendation: A.** Responses return both the UTC instant and the dealership-local time.
**Status: DECIDED (2026-12-21)**  
**Decision:** A. Store UTC instants (`timestamptz`); each dealership has an IANA zone; the API takes ISO-8601 with offset; responses return both the UTC instant and dealership-local time.

### OQ-2 Interval boundaries
**Why it matters.** It decides whether a job ending at 10:00 conflicts with one starting at 10:00. Off-by-one boundary bugs are the classic scheduling defect.

| Option | Trade-offs |
|---|---|
| A. Half-open `[start, end)`; back-to-back allowed | Standard; overlap test `a.start < b.end AND b.start < a.end`; matches PostgreSQL `tstzrange` default |
| B. Closed `[start, end]` | Back-to-back counts as a clash; wastes capacity |
| C. Half-open plus a fixed buffer between jobs | More realistic (handover, clean-up); one more rule to explain and test |

**Recommendation: A.** Mention a buffer as a future extension.
**Status: DECIDED (2026-12-21)**  
**Decision:** A. Half-open `[start, end)`; back-to-back allowed. A discrete slot table (one row per 15-minute slot per resource, UNIQUE per slot) was considered and rejected: more rows, data migration if the grid changes, DST changes the number of slots per day. Buffer between jobs is a future extension.

### OQ-3 Dealership opening hours
**Why it matters.** Without hours, a booking at 03:00 or one spanning midnight would succeed.

| Option | Trade-offs |
|---|---|
| A. Weekly hours per dealership (for example Mon–Fri 08:00–18:00); appointment must start and end within one day's hours | Realistic; small table; easy to test |
| B. One global window for all dealerships | Simplest; less realistic |
| C. No hours (24/7) | No code; produces silly bookings and weakens the demo |

**Recommendation: A.** No lunch breaks and no holiday calendar; record both as assumptions.
**Status: DECIDED (2026-12-21)**  
**Decision:** A, extended. Weekly opening hours **per dealership** in `dealership_opening_hours(dealership_id, day_of_week, opens, closes)`. **Several intervals per day are allowed** (for example a lunch break: 08:00-12:00 and 13:00-18:00). A day with no row is closed. An appointment must fit inside one interval. No holiday calendar (assumption).

### OQ-4 Source of service duration
**Why it matters.** The duration defines the interval that every availability check uses.

| Option | Trade-offs |
|---|---|
| A. Fixed minutes per service type | Simple; matches "standard labour time" |
| B. Per service type and dealership | Realistic for groups; more reference data |
| C. Per service type and vehicle model | Most accurate; needs model data we do not have |
| D. Client sends the duration | Flexible; client could under-book |

**Recommendation: A.**
**Status: DECIDED (2026-12-21)**  
**Decision:** B ("4a"). Each service type has a **default duration**; a dealership may **override** it in `dealership_service_duration`. The server resolves the duration (override, else default), computes `end_at` and stores it on the appointment (snapshot). The client never sends a duration or end time (400 if it does). All durations are multiples of the grid (CHECK on both tables).

### OQ-5 Start-time granularity
**Why it matters.** Free-form start times cause fragmentation (gaps of 7 minutes nobody can use) and make availability listing harder.

| Option | Trade-offs |
|---|---|
| A. 15-minute grid; reject other starts | Common in workshops; simple validation; makes OQ-7 easier |
| B. Any minute | No rule to explain; fragmentation |
| C. Grid configurable per dealership | Flexible; more config |

**Recommendation: A**, as a global setting. Durations are also multiples of 15.
**Status: DECIDED (2026-12-21)**  
**Decision:** A. 15-minute grid in the dealership's local time, zero seconds; off-grid start -> 400. The grid size is a **code constant** (`SlotGrid.MINUTES`), not configuration, because the duration CHECKs use the same value; changing it needs a migration.

### OQ-6 Desired time: exact or preferred
**Why it matters.** "At a desired time" can mean "exactly then" or "around then". It changes both the response and the algorithm.

| Option | Trade-offs |
|---|---|
| A. Exact; refuse if unavailable | Simple; matches "request ... at a desired time" literally |
| B. Exact; on refusal, suggest the next N free slots | Better user experience; needs a slot search |
| C. Book the nearest free slot automatically | Surprises the user; not what "desired" implies |

**Recommendation: A** for the core. B is a stretch goal built on OQ-7.
**Status: DECIDED (2026-12-21)**  
**Decision:** A + B. The desired time is exact. A refusal is 409 listing **all** applicable reasons (`NO_QUALIFIED_TECHNICIAN_AVAILABLE`, `NO_BAY_AVAILABLE`, `VEHICLE_ALREADY_BOOKED`, `SLOT_TAKEN_CONCURRENTLY`), no priority order. SHOULD: the 409 also carries `suggestedStartTimes` (the next 3 bookable starts, same day then following open days), built on the OQ-7 slot computation. Concurrency is tested by a natural race (asserts the invariant and that any of the reasons is returned) plus forced races (assert `SLOT_TAKEN_CONCURRENTLY` exactly).

### OQ-7 Separate availability query endpoint
**Why it matters.** "Real-Time Availability Check" may mean only the check inside the booking, or also a read endpoint (for example `GET /availability`) that a UI would call to show free slots.

| Option | Trade-offs |
|---|---|
| A. Check only inside booking | Minimum the brief needs |
| B. Also a read endpoint listing free start times for a dealership, service type and date | Useful for a real UI and the demo; more code and tests; listed slots are not reserved and can be taken before booking |

**Recommendation: A first, B as a stretch goal** if time remains after REQ-1 to REQ-3 and their tests.
**Status: DECIDED (2026-12-21)**  
**Decision:** MUST: the check inside booking. SHOULD: list **a whole day**: `GET /api/v1/dealerships/{id}/availability?serviceTypeId=&date=[&vehicleId=]` returns every bookable start time. Computed from one query per resource type for that day, not one query per slot. Key test: every listed start time can actually be booked. Results are not reservations.

---

## Resources and assignment

### OQ-8 How technician and bay are chosen
**Why it matters.** The brief says the record associates a technician and bay, but not who picks them. The rule must be deterministic or tests will be flaky.

| Option | Trade-offs |
|---|---|
| A. System assigns: first free qualified technician and first free bay by ID | Simple; deterministic; testable; uneven workload |
| B. System assigns, balancing load (fewest booked minutes that day) | Fairer; more logic and tests |
| C. Client may name a technician and/or bay; otherwise the system assigns | Supports "my usual technician"; more validation paths |

**Recommendation: A**, behind one small strategy interface so B can be argued in the design doc.
**Status: DECIDED (2026-12-21)**  
**Decision:** A. The system picks; candidates ordered by id behind a `CandidateOrdering` interface (least-busy documented as a swap). Constraints are named (`appointment_technician_no_overlap`, `appointment_bay_no_overlap`); the violated name is read from the PostgreSQL error (not parsed from text); only SQLSTATE 23P01 with one of these names triggers a retry; anything else is rethrown.
**Amendment (2026-12-22, Phase 3, D3-1/D3-2):** D3-1: after a technician or bay clash, the free ids of that resource type are re-queried in a fresh read-only transaction (the pre-check list is stale during a race) and ordered with `CandidateOrdering`. D3-2: SQLSTATE **40P01** (deadlock_detected), also read from the PostgreSQL error and not from text, is handled too: two uncommitted conflicting inserts wait on each other while checking an exclusion constraint. The resource is unknown, so the attempt is retried with the same technician and bay and counts towards the 3 attempts. Found by the natural race test (T3.5); with the D3-3 row locks (OQ-17) it is a safety net only.  
**Amendment (2026-12-22, Phase 3, D3-4):** the first choice stays the lowest id. After a clash, the replacement is a **random** free id from the D3-1 re-query (`CandidateOrdering.replacement`), because requests that lost the same race would otherwise all pick the same next id and clash again. Which resource a retried booking gets is therefore no longer predictable. Reason and measurements: OQ-17, D3-4.

### OQ-9 Qualification model
**Why it matters.** "Qualified Technician" is not defined. The model decides which technicians are candidates.

| Option | Trade-offs |
|---|---|
| A. Service type requires exactly one skill; technician has a set of skills | Simple many-to-many; enough to show the rule |
| B. Service type requires a set of skills; technician needs all of them | More expressive; slightly more complex query |
| C. Skill levels (technician level ≥ required level) | Realistic; more data and tests |

**Recommendation: A.** Data shape allows moving to B later.
**Status: DECIDED (2026-12-21)**  
**Decision:** A. A service type requires exactly one skill; a technician has a set of skills. `skill.code` UNIQUE. Seed data includes a free but unqualified technician (REQ-2.4).

### OQ-10 Bay capabilities
**Why it matters.** If some jobs need special bays (alignment rig, EV bay), a free bay is not always a usable bay.

| Option | Trade-offs |
|---|---|
| A. All bays in a dealership are equal | Simplest; matches the brief, which puts no condition on the bay |
| B. Bays have types; service type may require a bay type | Realistic; mirrors the technician rule; more data |

**Recommendation: A.** Mention B as an extension.
**Status: DECIDED (2026-12-21)**  
**Decision:** Changed from the original recommendation: `service_type.required_bay_type` must equal `service_bay.bay_type` (GENERAL, EV, ALIGNMENT). Seed data includes a free bay of the wrong type. Limitation documented: a general job cannot use a free EV bay.

### OQ-11 Technician working time and absences
**Why it matters.** A technician on leave or off shift is not available, even with no appointment.

| Option | Trade-offs |
|---|---|
| A. Technicians are available whenever the dealership is open | Simple; documented assumption |
| B. Per-technician shifts and absences | Realistic; another table and more test cases |

**Recommendation: A.**
**Status: DECIDED (2026-12-21)**  
**Decision:** **Provisional:** A. Technicians are available whenever their dealership is open (OQ-3 intervals); no shifts or absences, stated as an assumption. NICE-TO-HAVE if time remains: weekly technician shifts (`technician_shift`), where the appointment must also fit inside the technician's shift. Absences on specific dates are a future extension.
**Phase 6 (2026-12-22, D6-1..D6-3):** the NICE-TO-HAVE is implemented. Table `technician_shift` (V2): weekly local-time intervals per technician, on the 15-minute grid, no overlap. A technician without rows works the opening hours (so existing data is unchanged); once a technician has rows, a day without a row is off. The appointment must fit inside one shift; off shift counts as "not available" (reason `NO_QUALIFIED_TECHNICIAN_AVAILABLE`). Checked by the application only. Absences remain a future extension.

### OQ-12 Resource scope
**Why it matters.** It defines the candidate set: can a technician from another site be booked, and can a job be split across people or bays?

| Option | Trade-offs |
|---|---|
| A. Bay and technician each belong to one dealership; one technician and one bay for the whole appointment | Simple; matches the brief's single technician and single bay on the record |
| B. Technicians may work at several dealerships | Realistic for groups; cross-site clashes |
| C. Allow handover between technicians mid-job | Realistic; far more complex |

**Recommendation: A.**
**Status: DECIDED (2026-12-21)**  
**Decision:** A. Each bay and technician belongs to exactly one dealership (FK); candidates only from the requested dealership; one technician and one bay for the whole appointment.

---

## Customers, vehicles, reference data

### OQ-13 Where customers and vehicles come from
**Why it matters.** The brief books "for a specific vehicle" and records "the customer" but does not say how they enter the system.

| Option | Trade-offs |
|---|---|
| A. Seeded only | Fastest; demo is limited to seed data |
| B. Seeded plus minimal create endpoints (`POST /customers`, `POST /vehicles`) | Demo can add a new car; a little more code |
| C. Created inline in the booking request (upsert by VIN) | One call for the client; mixes concerns; duplicate-data risk |

**Recommendation: B**, VIN unique.
**Status: DECIDED (2026-12-21)**  
**Decision:** Seeded customers and vehicles are MUST; `POST` create endpoints are NICE-TO-HAVE. VIN UNIQUE, 17 characters, no I, O or Q (CHECK).
**Phase 6 (2026-12-22):** the create endpoints (T6.3, designed as D6-7/D6-8) were cut by the tech lead to keep the deadline; customers and vehicles come from the seed only. Moved to future extensions, together with keeping the VIN out of Hibernate's SQL error log lines once an endpoint can produce a duplicate VIN.

### OQ-14 Who is the user; customer identification
**Why it matters.** The request names the vehicle but the record must also hold the customer. The customer may be the owner, or whoever the advisor is booking for.

| Option | Trade-offs |
|---|---|
| A. Vehicle has an owner customer; the appointment takes that customer | No extra input; one source of truth; assumes owner = person booking |
| B. Request carries `customerId`; must match the vehicle's owner | Explicit; extra check and error case |
| C. Request carries `customerId`; any customer can book any vehicle | Supports fleet and drivers; no ownership check |

**Recommendation: A.** The "user" is a service advisor or the customer's app; no authentication (per CLAUDE.md).
**Status: DECIDED (2026-12-21)**  
**Decision:** `vehicle.owner_customer_id` NOT NULL. The request carries only `vehicleId`; `appointment.customer_id` is copied from the vehicle owner at booking time (snapshot). No authentication.

### OQ-15 Reference data management
**Why it matters.** Dealerships, bays, technicians, skills and service types must exist for any booking. Full CRUD would take time away from the core.

| Option | Trade-offs |
|---|---|
| A. Seeded by database migration; read-only GET endpoints | Fast; reproducible demo and tests |
| B. Full CRUD APIs | Complete; much more code outside the core |

**Recommendation: A.**
**Status: DECIDED (2026-12-21)**  
**Decision:** Schema in Flyway `db/migration`; demo data in `db/seed`, enabled only for the run profile. Integration tests create their own data. Read-only `GET` endpoints for dealerships and service types are NICE-TO-HAVE.

---

## Booking behaviour

### OQ-16 Booking flow and statuses
**Why it matters.** "Before confirming" could mean one atomic step, or a request that is confirmed later (by a person or a second call).

| Option | Trade-offs |
|---|---|
| A. One synchronous `POST /appointments`: validate, check, assign, persist as `CONFIRMED` in one transaction | Simple; atomic; clear outcome |
| B. Two steps: create `PENDING` hold with expiry, then confirm | Mirrors basket checkout; needs expiry handling |
| C. Asynchronous: accept, process in background, notify | Scales under load; needs messaging (out of scope) |

**Recommendation: A.** Statuses `CONFIRMED` and `CANCELLED` (see OQ-19).
**Status: DECIDED (2026-12-21)**  
**Decision:** One `POST /api/v1/appointments` returning 201 + `Location`. `GET /api/v1/appointments/{id}` is MUST. Statuses `CONFIRMED`, `CANCELLED` (varchar + CHECK).

### OQ-17 Concurrency and double booking
**Why it matters.** Two requests can both see the last bay as free and both confirm. That breaks REQ-2.8. A check-then-insert without protection **will** double book under load.

| Option | Trade-offs |
|---|---|
| A. Lock the dealership row (`SELECT ... FOR UPDATE`) during check and insert | Simple and correct; serialises bookings per dealership, which is fine for workshop volumes |
| B. PostgreSQL exclusion constraints on bay and technician time ranges (`EXCLUDE USING gist`) | The database guarantees the rule even if code has a bug; PostgreSQL-only; must retry with another candidate on violation |
| C. `SERIALIZABLE` isolation plus retry | Generic; retry logic and failure modes are harder to explain |
| D. In-memory lock (`synchronized`) | Breaks with more than one instance; not acceptable |

**Recommendation: A, plus B as a safety net.** Prove it with a test that fires concurrent requests for the last slot.
**Status: DECIDED (2026-12-21)**  
**Decision:** Changed from the original recommendation: **database enforcement only**, no dealership-row lock. `btree_gist` exclusion constraints on `tstzrange(start_at, end_at, '[)')` per technician and per bay, `WHERE status = 'CONFIRMED'`. Each insert attempt runs in **its own READ COMMITTED transaction** (PostgreSQL aborts a transaction after a failed statement, so retrying inside one cannot work). At most 3 attempts from the single pre-check candidate list; then 409 `SLOT_TAKEN_CONCURRENTLY`.
**Amendment (2026-12-22, Phase 3, D3-3):** "database enforcement only" still holds: the exclusion constraints are the only correctness guard. In addition, each attempt's write transaction locks the vehicle, technician and bay rows (`PESSIMISTIC_WRITE`, JPQL; Hibernate emits `FOR NO KEY UPDATE`) in that fixed order before the insert. The locks only reduce contention: without them, conflicting uncommitted inserts deadlock (40P01), and PostgreSQL resolves the deadlocks one per `deadlock_timeout` (1 s). Measured with 8 simultaneous requests for one slot: 23 557 ms and 23 deadlocks without the locks; about 650 ms and 0 deadlocks with them. The T3.7 mutation check (constraints dropped, locks kept) still double-books, 8 x 201, so the locks are not the guard. Candidates now come from the pre-check plus a re-query after a clash (D3-1, see OQ-8).  
**Amendment (2026-12-22, Phase 3, D3-4):** at most **10** attempts instead of 3, together with the random replacement (OQ-8). With 3 attempts and lowest id first, bookings were refused with `SLOT_TAKEN_CONCURRENTLY` while resources were still free. Measured over HTTP, 10 simultaneous requests, 10 technicians and 10 bays free, 6 rounds each, bookings confirmed out of 10: 3 attempts + lowest id: 2-3; 10 attempts + lowest id: 7-8; 3 attempts + random: 7-8; 10 attempts + random: 10 in every round. The limit still bounds the work per request; a larger burst on one slot can still exhaust it: repeating the race 300 times with 10 requests, 1 round had a request that used all 10 attempts and was refused; 1000 repeats with 6 requests had none (at most 8 attempts).

### OQ-18 Idempotency
**Why it matters.** A client that times out and retries could create two appointments for one intent.

| Option | Trade-offs |
|---|---|
| A. None | No code; retries can duplicate (partly blocked by OQ-20) |
| B. Optional `Idempotency-Key` header stored with a unique constraint; repeat returns the first result | Standard practice; small table or column; a few tests |
| C. Rely on OQ-20 only (same vehicle cannot overlap) | Free; the retry gets a 409 instead of the original success |

**Recommendation: B.** If time runs short, C plus a documented note.
**Status: DECIDED (2026-12-21)**  
**Decision:** `Idempotency-Key` header is NICE-TO-HAVE (same key + same body -> original 201; different body -> 422). MUST fallback: OQ-20 makes a retried duplicate a 409 that names the existing appointment.
**Phase 6 (2026-12-22, D6-4..D6-6):** implemented. Table `idempotency_key` (V3), hash of the canonical request, no TTL. Only a 201 stores a key; a replay returns 201, the same `Location` and `Idempotent-Replayed: true`, with the appointment as it is now (CANCELLED after a cancel). Different request -> 422 `IDEMPOTENCY_KEY_REUSED`. Two requests with the same key at the same time: the primary key decides (the key row is the first write of the insert transaction). A twin that commits between the key lookup and the pre-check no longer turns into a 409: before any NOT_BOOKABLE leaves the service the key is read once more (D6-12, tech lead review), so the request replays (or gets 422). The OQ-20 fallback still covers requests without a key.

### OQ-19 Cancellation and rescheduling
**Why it matters.** Not in the brief. Without cancellation, a wrong booking blocks resources for good.

| Option | Trade-offs |
|---|---|
| A. Out of scope | Least work |
| B. Cancel only: `CANCELLED` status frees the resources | Small; shows lifecycle; useful in the demo |
| C. Cancel and reschedule | Reschedule = cancel + book atomically; more edge cases |

**Recommendation: B.**
**Status: DECIDED (2026-12-21)**  
**Decision:** `POST /api/v1/appointments/{id}/cancel` is MUST: CONFIRMED -> CANCELLED, which frees the slot through the partial constraints. Cancelling twice -> 409. Cancelling an appointment whose start is not in the future -> 422. Rescheduling is out of scope.

### OQ-20 Same vehicle in overlapping appointments
**Why it matters.** A vehicle cannot be in two bays at once. The brief only constrains bays and technicians.

| Option | Trade-offs |
|---|---|
| A. Reject overlapping confirmed appointments for the same vehicle | Physically correct; one more check; blocks duplicate retries |
| B. Allow | No code; allows impossible schedules |

**Recommendation: A.**
**Status: DECIDED (2026-12-21)**  
**Decision:** Reject. Third constraint `appointment_vehicle_no_overlap`. Not retried (no other candidate can fix it): 409 `VEHICLE_ALREADY_BOOKED` with `conflictingAppointmentId`. The pre-check also tests it.

### OQ-21 Booking window
**Why it matters.** Bookings in the past, or years ahead, are almost always mistakes.

| Option | Trade-offs |
|---|---|
| A. Reject starts in the past | Minimum sanity rule |
| B. A plus a maximum horizon (for example 90 days) | Bounds data growth and query size |
| C. A plus a minimum lead time (for example 2 hours) | Realistic for the workshop; can confuse demos |

**Recommendation: B**, horizon configurable.
**Status: DECIDED (2026-12-21)**  
**Decision:** Start in the past or more than 90 days ahead -> 422. `BookingWindow.MAX_DAYS_AHEAD` code constant; "now" from an injected `Clock`.

### OQ-22 Error responses
**Why it matters.** The client mock (OpenAPI, cURL) must show clear outcomes, especially *why* a booking failed.

| Option | Trade-offs |
|---|---|
| A. `400` invalid input, `404` unknown reference, `409` no availability, `422` business-rule violation; RFC 9457 problem details with a reason code (`NO_BAY_AVAILABLE`, `NO_QUALIFIED_TECHNICIAN_AVAILABLE`...) | Clear, standard, testable |
| B. Generic `400` with a message | Simpler; clients cannot branch on the reason |

**Recommendation: A.**
**Status: DECIDED (2026-12-21)**  
**Decision:** Spring `ProblemDetail` (RFC 9457, which replaced 7807 with the same format), always with a machine-readable `code`. 400 malformed / validation / unknown field / off-grid; 404 unknown dealership, vehicle, service type or appointment; 409 not bookable (`reasons[]`); 422 well-formed but breaks a business rule.
**Amended 2026-12-22 (Phase 5 review, D5-11, tech lead):** unexpected exceptions are classified in one place, `ErrorCode.forUnexpected`: a temporary infrastructure failure (database unreachable, no transaction, query timeout) -> 503 `SERVICE_UNAVAILABLE` with `Retry-After: 5`; anything else -> 500 `INTERNAL_ERROR`. Both are rendered by the one handler, `ApiExceptionHandler`.

---

## Non-functional and technical

### OQ-23 Non-functional targets
**Why it matters.** The brief asks us to "consider" scalability, performance and reliability but gives no numbers, so we cannot claim to meet them.

| Option | Trade-offs |
|---|---|
| A. State assumed scale in the design doc (for example 500 dealerships, ~20 bays each, peak a few bookings per second) and design for it | Concrete; shows foresight |
| B. No numbers, qualitative discussion | Easy; weaker |
| C. Load test against a target | Strong evidence; time we may not have |

**Recommendation: A.** Optionally add a small concurrency test as evidence.
**Status: DECIDED (2026-12-21)**  
**Decision:** The design doc states an assumed scale (~500 dealerships, ~10 bays and ~15 technicians each, a few bookings per second at peak). Evidence: indexes behind the overlap rules and the concurrency tests; no load test.
**Note (2026-12-22, Phase 4, D4-6):** day listing = 3 queries per open day plus about 5 lookups; 409 suggestions walk day by day, so at most 3 × 91 = 273 queries when nothing is free for the whole 90-day window (usually 3); a dealership with no qualified technician or no bay of the type stops after the first open day. A range query (3 queries for the whole window, ~10k rows at the assumed scale) is a possible later optimisation, not needed now.

### OQ-24 Observability scope
**Why it matters.** The design doc must give an observability strategy. Implementation depth is our choice.

| Option | Trade-offs |
|---|---|
| A. Structured (JSON) logs with correlation ID; Actuator health; Micrometer metrics (bookings confirmed and rejected by reason, check latency) | Real and demoable; low cost in Spring Boot |
| B. A plus distributed tracing (Micrometer Tracing / OpenTelemetry) | Complete story; little value with one service |
| C. Logs only | Weak |

**Recommendation: A** in code; describe B in the design doc.
**Status: DECIDED (2026-12-21)**  
**Decision:** MUST: structured JSON logs; `X-Request-Id` accepted only if it matches UUID or `[A-Za-z0-9-]{1,64}`, otherwise generated (prevents log injection), put in the log context and echoed. Actuator health, info, prometheus. Metrics with bounded tags: `booking.outcome{result,reason}`, timer on the booking path, `booking.retry{resource}`. Tracing described in the design doc only.
**Amended 2026-12-22 (Phase 5, D5-5, tech lead):** `booking.retry{resource}` is renamed `booking.conflict{resource}` (`booking_conflict_total`): it counts every conflict at insert time, including a vehicle conflict and the conflict that ends in give-up, neither of which is retried. Values of `resource`: technician, bay, vehicle, deadlock. Also (D5-6): health shows no details (no authentication, OQ-14).

### OQ-25 Persistent database
**Why it matters.** The brief requires "a persistent database". The choice affects how OQ-17 can be enforced and how tests run.

| Option | Trade-offs |
|---|---|
| A. PostgreSQL via Docker Compose; Flyway migrations; Testcontainers in tests | Production-like; supports exclusion constraints and range types; needs Docker |
| B. H2 in file mode | No Docker; no exclusion constraints; behaviour differs from production databases |
| C. PostgreSQL in the app, H2 in tests | Fast tests; tests miss real locking behaviour |

**Recommendation: A.** The scaffold already includes `spring-boot-docker-compose`.
**Status: DECIDED (2026-12-21)**  
**Decision:** PostgreSQL 16 via `compose.yaml` for running; Testcontainers with the same image for tests; Flyway; no H2.

---

## Added during the decision session

### OQ-26 Spring Boot version
**Why it matters.** The scaffold uses Boot 4.x. Spring Boot 3.5 left open-source support on 2026-06-30; Boot 4 moves to Jackson 3 and Testcontainers 2, so library versions must line up.

| Option | Trade-offs |
|---|---|
| A. Latest stable Boot 4.x | Supported; some libraries need their Boot-4 line (springdoc 3.x) |
| B. Boot 3.5 | Familiar, but past open-source support; Testcontainers 1.x has Docker 29 issues |

**Status: DECIDED (2026-12-21)**  
**Decision:** A, the latest stable 4.x (not 4.0.x, whose open-source support ends this month). A dependency spike, time-boxed to 45 minutes, must pass `./mvnw verify` with an empty Testcontainers test and springdoc before any feature work. If it fails, stop and ask before changing versions.

