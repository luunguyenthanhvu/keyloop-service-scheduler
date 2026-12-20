# Open Questions: Scenario A (Backend)

Gaps and ambiguities in the brief. The brief says: *"If a requirement is unclear, please make a reasonable assumption and document it in your System Design Document."*

Each question lists why it matters, options with trade-offs, and a **recommendation (proposal only)**. All are **OPEN** until the tech lead decides. When decided, set the status to `DECIDED (yyyy-mm-dd)`, record the choice, and copy it to "Agreed decisions" in `CLAUDE.md`.

**Impact**: **C** = affects correctness of booking outcomes, **S** = affects scope or effort, **Q** = quality or presentation.

## Index

| ID | Topic | Impact | Recommendation (short) | Status |
|---|---|---|---|---|
| OQ-1 | Time zones and time representation | C | Store UTC instants; each dealership has an IANA zone | OPEN |
| OQ-2 | Interval boundaries | C | Half-open `[start, end)`; back-to-back allowed | OPEN |
| OQ-3 | Dealership opening hours | C | Weekly hours per dealership; booking must fit in one day | OPEN |
| OQ-4 | Source of service duration | C | Fixed minutes per service type | OPEN |
| OQ-5 | Start-time granularity | C | 15-minute grid | OPEN |
| OQ-6 | Desired time: exact or preferred | S | Exact; refuse if unavailable | OPEN |
| OQ-7 | Separate availability query endpoint | S | Stretch goal after core booking | OPEN |
| OQ-8 | How technician and bay are chosen | C | System assigns, deterministic order | OPEN |
| OQ-9 | Qualification model | C | Service type requires one skill; technician has many | OPEN |
| OQ-10 | Bay capabilities | C | All bays in a dealership are equal | OPEN |
| OQ-11 | Technician working time and absences | C | Available during opening hours; no absences | OPEN |
| OQ-12 | Resource scope | C | Bay and technician belong to one dealership; one of each per appointment | OPEN |
| OQ-13 | Where customers and vehicles come from | S | Seeded, with minimal create endpoints | OPEN |
| OQ-14 | Who is the user; customer identification | C | Customer derived from the vehicle's owner | OPEN |
| OQ-15 | Reference data management | S | Seeded by migrations; read-only endpoints | OPEN |
| OQ-16 | Booking flow and statuses | C | Single synchronous call; `CONFIRMED` / `CANCELLED` | OPEN |
| OQ-17 | Concurrency and double booking | C | Lock per dealership + DB exclusion constraints | OPEN |
| OQ-18 | Idempotency | C | Optional `Idempotency-Key` header | OPEN |
| OQ-19 | Cancellation and rescheduling | S | Cancel in scope; reschedule out | OPEN |
| OQ-20 | Same vehicle in overlapping appointments | C | Reject | OPEN |
| OQ-21 | Booking window | C | Reject past starts; 90-day horizon | OPEN |
| OQ-22 | Error responses | Q | 400/404/409/422, RFC 9457 problem details | OPEN |
| OQ-23 | Non-functional targets | Q | State assumed scale in design doc | OPEN |
| OQ-24 | Observability scope | Q | Structured logs + correlation ID, Actuator metrics | OPEN |
| OQ-25 | Persistent database | C | PostgreSQL (Docker Compose), Testcontainers in tests | OPEN |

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
**Status: OPEN**

### OQ-2 Interval boundaries
**Why it matters.** It decides whether a job ending at 10:00 conflicts with one starting at 10:00. Off-by-one boundary bugs are the classic scheduling defect.

| Option | Trade-offs |
|---|---|
| A. Half-open `[start, end)`; back-to-back allowed | Standard; overlap test `a.start < b.end AND b.start < a.end`; matches PostgreSQL `tstzrange` default |
| B. Closed `[start, end]` | Back-to-back counts as a clash; wastes capacity |
| C. Half-open plus a fixed buffer between jobs | More realistic (handover, clean-up); one more rule to explain and test |

**Recommendation: A.** Mention a buffer as a future extension.
**Status: OPEN**

### OQ-3 Dealership opening hours
**Why it matters.** Without hours, a booking at 03:00 or one spanning midnight would succeed.

| Option | Trade-offs |
|---|---|
| A. Weekly hours per dealership (for example Mon–Fri 08:00–18:00); appointment must start and end within one day's hours | Realistic; small table; easy to test |
| B. One global window for all dealerships | Simplest; less realistic |
| C. No hours (24/7) | No code; produces silly bookings and weakens the demo |

**Recommendation: A.** No lunch breaks and no holiday calendar; record both as assumptions.
**Status: OPEN**

### OQ-4 Source of service duration
**Why it matters.** The duration defines the interval that every availability check uses.

| Option | Trade-offs |
|---|---|
| A. Fixed minutes per service type | Simple; matches "standard labour time" |
| B. Per service type and dealership | Realistic for groups; more reference data |
| C. Per service type and vehicle model | Most accurate; needs model data we do not have |
| D. Client sends the duration | Flexible; client could under-book |

**Recommendation: A.**
**Status: OPEN**

### OQ-5 Start-time granularity
**Why it matters.** Free-form start times cause fragmentation (gaps of 7 minutes nobody can use) and make availability listing harder.

| Option | Trade-offs |
|---|---|
| A. 15-minute grid; reject other starts | Common in workshops; simple validation; makes OQ-7 easier |
| B. Any minute | No rule to explain; fragmentation |
| C. Grid configurable per dealership | Flexible; more config |

**Recommendation: A**, as a global setting. Durations are also multiples of 15.
**Status: OPEN**

### OQ-6 Desired time: exact or preferred
**Why it matters.** "At a desired time" can mean "exactly then" or "around then". It changes both the response and the algorithm.

| Option | Trade-offs |
|---|---|
| A. Exact; refuse if unavailable | Simple; matches "request ... at a desired time" literally |
| B. Exact; on refusal, suggest the next N free slots | Better user experience; needs a slot search |
| C. Book the nearest free slot automatically | Surprises the user; not what "desired" implies |

**Recommendation: A** for the core. B is a stretch goal built on OQ-7.
**Status: OPEN**

### OQ-7 Separate availability query endpoint
**Why it matters.** "Real-Time Availability Check" may mean only the check inside the booking, or also a read endpoint (for example `GET /availability`) that a UI would call to show free slots.

| Option | Trade-offs |
|---|---|
| A. Check only inside booking | Minimum the brief needs |
| B. Also a read endpoint listing free start times for a dealership, service type and date | Useful for a real UI and the demo; more code and tests; listed slots are not reserved and can be taken before booking |

**Recommendation: A first, B as a stretch goal** if time remains after REQ-1 to REQ-3 and their tests.
**Status: OPEN**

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
**Status: OPEN**

### OQ-9 Qualification model
**Why it matters.** "Qualified Technician" is not defined. The model decides which technicians are candidates.

| Option | Trade-offs |
|---|---|
| A. Service type requires exactly one skill; technician has a set of skills | Simple many-to-many; enough to show the rule |
| B. Service type requires a set of skills; technician needs all of them | More expressive; slightly more complex query |
| C. Skill levels (technician level ≥ required level) | Realistic; more data and tests |

**Recommendation: A.** Data shape allows moving to B later.
**Status: OPEN**

### OQ-10 Bay capabilities
**Why it matters.** If some jobs need special bays (alignment rig, EV bay), a free bay is not always a usable bay.

| Option | Trade-offs |
|---|---|
| A. All bays in a dealership are equal | Simplest; matches the brief, which puts no condition on the bay |
| B. Bays have types; service type may require a bay type | Realistic; mirrors the technician rule; more data |

**Recommendation: A.** Mention B as an extension.
**Status: OPEN**

### OQ-11 Technician working time and absences
**Why it matters.** A technician on leave or off shift is not available, even with no appointment.

| Option | Trade-offs |
|---|---|
| A. Technicians are available whenever the dealership is open | Simple; documented assumption |
| B. Per-technician shifts and absences | Realistic; another table and more test cases |

**Recommendation: A.**
**Status: OPEN**

### OQ-12 Resource scope
**Why it matters.** It defines the candidate set: can a technician from another site be booked, and can a job be split across people or bays?

| Option | Trade-offs |
|---|---|
| A. Bay and technician each belong to one dealership; one technician and one bay for the whole appointment | Simple; matches the brief's single technician and single bay on the record |
| B. Technicians may work at several dealerships | Realistic for groups; cross-site clashes |
| C. Allow handover between technicians mid-job | Realistic; far more complex |

**Recommendation: A.**
**Status: OPEN**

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
**Status: OPEN**

### OQ-14 Who is the user; customer identification
**Why it matters.** The request names the vehicle but the record must also hold the customer. The customer may be the owner, or whoever the advisor is booking for.

| Option | Trade-offs |
|---|---|
| A. Vehicle has an owner customer; the appointment takes that customer | No extra input; one source of truth; assumes owner = person booking |
| B. Request carries `customerId`; must match the vehicle's owner | Explicit; extra check and error case |
| C. Request carries `customerId`; any customer can book any vehicle | Supports fleet and drivers; no ownership check |

**Recommendation: A.** The "user" is a service advisor or the customer's app; no authentication (per CLAUDE.md).
**Status: OPEN**

### OQ-15 Reference data management
**Why it matters.** Dealerships, bays, technicians, skills and service types must exist for any booking. Full CRUD would take time away from the core.

| Option | Trade-offs |
|---|---|
| A. Seeded by database migration; read-only GET endpoints | Fast; reproducible demo and tests |
| B. Full CRUD APIs | Complete; much more code outside the core |

**Recommendation: A.**
**Status: OPEN**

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
**Status: OPEN**

### OQ-17 Concurrency and double booking
**Why it matters.** Two requests can both see the last bay as free and both confirm. That breaks REQ-2.8. A check-then-insert without protection **will** double book under load.

| Option | Trade-offs |
|---|---|
| A. Lock the dealership row (`SELECT ... FOR UPDATE`) during check and insert | Simple and correct; serialises bookings per dealership, which is fine for workshop volumes |
| B. PostgreSQL exclusion constraints on bay and technician time ranges (`EXCLUDE USING gist`) | The database guarantees the rule even if code has a bug; PostgreSQL-only; must retry with another candidate on violation |
| C. `SERIALIZABLE` isolation plus retry | Generic; retry logic and failure modes are harder to explain |
| D. In-memory lock (`synchronized`) | Breaks with more than one instance; not acceptable |

**Recommendation: A, plus B as a safety net.** Prove it with a test that fires concurrent requests for the last slot.
**Status: OPEN**

### OQ-18 Idempotency
**Why it matters.** A client that times out and retries could create two appointments for one intent.

| Option | Trade-offs |
|---|---|
| A. None | No code; retries can duplicate (partly blocked by OQ-20) |
| B. Optional `Idempotency-Key` header stored with a unique constraint; repeat returns the first result | Standard practice; small table or column; a few tests |
| C. Rely on OQ-20 only (same vehicle cannot overlap) | Free; the retry gets a 409 instead of the original success |

**Recommendation: B.** If time runs short, C plus a documented note.
**Status: OPEN**

### OQ-19 Cancellation and rescheduling
**Why it matters.** Not in the brief. Without cancellation, a wrong booking blocks resources for good.

| Option | Trade-offs |
|---|---|
| A. Out of scope | Least work |
| B. Cancel only: `CANCELLED` status frees the resources | Small; shows lifecycle; useful in the demo |
| C. Cancel and reschedule | Reschedule = cancel + book atomically; more edge cases |

**Recommendation: B.**
**Status: OPEN**

### OQ-20 Same vehicle in overlapping appointments
**Why it matters.** A vehicle cannot be in two bays at once. The brief only constrains bays and technicians.

| Option | Trade-offs |
|---|---|
| A. Reject overlapping confirmed appointments for the same vehicle | Physically correct; one more check; blocks duplicate retries |
| B. Allow | No code; allows impossible schedules |

**Recommendation: A.**
**Status: OPEN**

### OQ-21 Booking window
**Why it matters.** Bookings in the past, or years ahead, are almost always mistakes.

| Option | Trade-offs |
|---|---|
| A. Reject starts in the past | Minimum sanity rule |
| B. A plus a maximum horizon (for example 90 days) | Bounds data growth and query size |
| C. A plus a minimum lead time (for example 2 hours) | Realistic for the workshop; can confuse demos |

**Recommendation: B**, horizon configurable.
**Status: OPEN**

### OQ-22 Error responses
**Why it matters.** The client mock (OpenAPI, cURL) must show clear outcomes, especially *why* a booking failed.

| Option | Trade-offs |
|---|---|
| A. `400` invalid input, `404` unknown reference, `409` no availability, `422` business-rule violation; RFC 9457 problem details with a reason code (`NO_BAY_AVAILABLE`, `NO_QUALIFIED_TECHNICIAN_AVAILABLE`...) | Clear, standard, testable |
| B. Generic `400` with a message | Simpler; clients cannot branch on the reason |

**Recommendation: A.**
**Status: OPEN**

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
**Status: OPEN**

### OQ-24 Observability scope
**Why it matters.** The design doc must give an observability strategy. Implementation depth is our choice.

| Option | Trade-offs |
|---|---|
| A. Structured (JSON) logs with correlation ID; Actuator health; Micrometer metrics (bookings confirmed and rejected by reason, check latency) | Real and demoable; low cost in Spring Boot |
| B. A plus distributed tracing (Micrometer Tracing / OpenTelemetry) | Complete story; little value with one service |
| C. Logs only | Weak |

**Recommendation: A** in code; describe B in the design doc.
**Status: OPEN**

### OQ-25 Persistent database
**Why it matters.** The brief requires "a persistent database". The choice affects how OQ-17 can be enforced and how tests run.

| Option | Trade-offs |
|---|---|
| A. PostgreSQL via Docker Compose; Flyway migrations; Testcontainers in tests | Production-like; supports exclusion constraints and range types; needs Docker |
| B. H2 in file mode | No Docker; no exclusion constraints; behaviour differs from production databases |
| C. PostgreSQL in the app, H2 in tests | Fast tests; tests miss real locking behaviour |

**Recommendation: A.** The scaffold already includes `spring-boot-docker-compose`.
**Status: OPEN**
