# Requirements: Scenario A, Unified Service Scheduler (Backend)

Source: [challenge/brief.md](challenge/brief.md). Scope: **backend layer only**. The client is mocked with an OpenAPI spec and cURL examples.

**Source labels used below**
- **Stated**: the brief says it.
- **Derived**: follows directly from the stated wording. It is not a new rule; the stated text cites the source.

Anything that would need a choice (hours, time zones, assignment rules, concurrency mechanism...) is **not** a requirement. Those are in [open-questions.md](open-questions.md). Acceptance criteria below use "available", "qualified" and "service duration" as the brief does; their exact definitions depend on those open questions.

---

## 1. Functional requirements

### REQ-1 Resource Constrained Booking
> "Allow a user to request a service appointment for a specific vehicle, service type, and dealership at a desired time."

| ID | Source | Given / When / Then |
|---|---|---|
| REQ-1.1 | Stated | **Given** a vehicle, a service type, a dealership and a desired start time<br>**When** a user requests a service appointment with these four inputs<br>**Then** the system processes the request and returns either a confirmed appointment or a refusal |
| REQ-1.2 | Derived (the request is "for a specific vehicle, service type, and dealership at a desired time") | **Given** a request where the vehicle, service type, dealership or desired time is missing<br>**When** the user submits it<br>**Then** no appointment is created |
| REQ-1.3 | Derived ("specific" vehicle, service type and dealership) | **Given** a request that references a vehicle, service type or dealership the system does not know<br>**When** the user submits it<br>**Then** no appointment is created |
| REQ-1.4 | Derived ("resource constrained") | **Given** any request<br>**When** it is processed<br>**Then** the outcome is decided by the availability of service bays and qualified technicians (REQ-2) |

### REQ-2 Real-Time Availability Check
> "Before confirming, check for the availability of both a ServiceBay and a qualified Technician for the entire service duration."

| ID | Source | Given / When / Then |
|---|---|---|
| REQ-2.1 | Stated | **Given** at least one service bay free for the whole interval from the desired time to desired time + service duration (boundary rule: OQ-2) **and** at least one technician qualified for the service type who is free for the whole interval<br>**When** the booking is requested<br>**Then** the appointment is confirmed |
| REQ-2.2 | Stated ("both") | **Given** a qualified technician is free but **no** service bay is free for the whole interval<br>**When** the booking is requested<br>**Then** the appointment is not confirmed |
| REQ-2.3 | Stated ("both") | **Given** a service bay is free but **no** qualified technician is free for the whole interval<br>**When** the booking is requested<br>**Then** the appointment is not confirmed |
| REQ-2.4 | Stated ("qualified") | **Given** the only free technicians are not qualified for the requested service type<br>**When** the booking is requested<br>**Then** the appointment is not confirmed |
| REQ-2.5 | Stated ("entire service duration") | **Given** a bay or technician that is free at the desired start time but busy at some point before the service would end<br>**When** the booking is requested<br>**Then** that bay or technician is treated as unavailable |
| REQ-2.6 | Stated ("Before confirming") | **Given** any booking request<br>**When** it is processed<br>**Then** the availability check completes before any appointment is confirmed or persisted |
| REQ-2.7 | Derived ("Real-Time") | **Given** an appointment was confirmed for a bay or technician<br>**When** a later request needs the same bay or technician in an overlapping interval<br>**Then** the later check sees the earlier appointment and does not use that resource |
| REQ-2.8 | Derived (REQ-2.1 + REQ-2.7: the check must hold at the moment of confirmation) | **Given** two requests that compete for the last free bay or technician for overlapping intervals, submitted at the same time<br>**When** both are processed<br>**Then** at most one is confirmed for that resource. **No bay or technician is ever in two overlapping confirmed appointments.** |

### REQ-3 Confirmed Appointment Record
> "Upon success, create a persistent Appointment record associating the customer, vehicle, technician, and service bay."

| ID | Source | Given / When / Then |
|---|---|---|
| REQ-3.1 | Stated | **Given** a booking request that passes the availability check<br>**When** it is confirmed<br>**Then** an Appointment record is created that references the customer, the vehicle, the assigned technician and the assigned service bay |
| REQ-3.2 | Stated ("persistent"; Part 2: "use a persistent database") | **Given** a confirmed appointment<br>**When** the application is restarted<br>**Then** the appointment can still be retrieved |
| REQ-3.3 | Derived ("Upon success") | **Given** a booking request that fails validation or the availability check<br>**When** it is processed<br>**Then** no Appointment record is created |
| REQ-3.4 | Derived (the record exists to be the outcome of the booking) | **Given** a confirmed appointment<br>**When** the response is returned<br>**Then** it identifies the appointment and the assigned technician and service bay |

### REQ-4 Backend delivery constraints (Part 2)

| ID | Source | Requirement |
|---|---|---|
| REQ-4.1 | Stated | The backend exposes a RESTful API. |
| REQ-4.2 | Stated | The backend uses a persistent database. |
| REQ-4.3 | Stated | The client layer is mocked or stubbed: test harness, cURL examples, or an API contract such as an OpenAPI spec. *(Chosen: OpenAPI spec + cURL examples.)* |
| REQ-4.4 | Stated | The implementation fulfils the acceptance criteria of Scenario A for the backend layer (REQ-1 to REQ-3). |
| REQ-4.5 | Stated | A suite of tests validates the core business logic. |

---

## 2. Non-functional expectations

The brief says: *"your design and implementation should consider scalability, performance, reliability, maintainability, and observability."* It gives **no numeric targets** (see open questions OQ-23 and OQ-24).

| Quality | What the brief states | What that asks of us |
|---|---|---|
| Scalability | "should consider" | The design doc explains how the design behaves with more dealerships, bays, technicians and bookings. |
| Performance | "should consider" | The availability check stays efficient as appointments grow; the design doc discusses this. |
| Reliability | "should consider" | Correct outcomes under failures and concurrent requests (see REQ-2.8). |
| Maintainability | "should consider" | Clear structure, readable code, tests (REQ-4.5). |
| Observability | "should consider"; the design doc must include a "strategy for observability (e.g., logging, metrics, tracing)" | An observability section in the design doc, reflected in the implementation. |
| Ambiguity handling | "make a reasonable assumption and document it in your System Design Document" | Every assumption appears in the design doc. |

---

## 3. Deliverables checklist

Status 2026-12-22 (Phase 7, T7.3). A ticked box links to its artefact. Open: the tech lead's review of the AI Collaboration Narrative draft, and the video (T7.5).

### 3.1 System Design Document (Part 1): [system-design.md](system-design.md)
- [x] Architecture diagram ([section 2](system-design.md#2-architecture); C4 detail in [architecture/](architecture/))
- [x] Brief description of each component's role ([component roles](system-design.md#component-roles))
- [x] Explanation of the data flow ([section 4](system-design.md#4-data-flow); flows in [architecture/flows/](architecture/flows/))
- [x] Chosen technologies with justifications ([section 6](system-design.md#6-technology-choices))
- [x] Observability strategy (logging, metrics, tracing) ([section 7](system-design.md#7-observability))
- [x] Dedicated section: how GenAI was used in the design phase ([section 12](system-design.md#12-how-genai-was-used-in-the-design-phase))
- [x] Documented assumptions for ambiguous requirements ([section 9](system-design.md#9-assumptions), [assumptions.md](assumptions.md), [open-questions.md](open-questions.md))

### 3.2 Working code (Git repository)
- [x] Backend implementation fulfilling REQ-1 to REQ-3 (`src/main/java`; flow tests `F1FlowIT`, `F3FlowIT`, `F4FlowIT`, `F5FlowIT`)
- [x] RESTful API (REQ-4.1) ([README, API at a glance](../README.md#api-at-a-glance))
- [x] Persistent database (REQ-4.2) (PostgreSQL 16, Flyway `src/main/resources/db/migration`; [data-model.md](architecture/data-model.md))
- [x] Client mock: OpenAPI spec (REQ-4.3) ([api/openapi.yaml](api/openapi.yaml), checked by `OpenApiSpecIT`)
- [x] Client mock: cURL examples (REQ-4.3) ([curl-examples.md](curl-examples.md)); also a Swagger UI walkthrough and a Postman collection ([manual-testing.md](manual-testing.md))
- [x] Test suite validating core business logic (REQ-4.5) (252 + 194 tests, [README, Tests](../README.md#tests))

### 3.3 README.md: [README.md](../README.md)
- [x] How to build ([Build it](../README.md#build-it))
- [x] How to run ([Run it](../README.md#run-it))
- [x] How to test ([Test it](../README.md#test-it))
- [ ] **AI Collaboration Narrative** section ([draft](../README.md#ai-collaboration-narrative), written by the AI from [ai-log.md](ai-log.md) at the tech lead's request; tick after the tech lead's review):
  - [ ] High-level strategy for guiding the AI
  - [ ] Process for verifying and refining its output
  - [ ] How final code quality was ensured

### 3.4 Video (5 to 10 minutes) (T7.5, tech lead)
- [ ] Brief introduction: yourself and the chosen scenario
- [ ] Walkthrough of system design and implementation highlights
- [ ] AI collaboration story (1 to 2 minutes)
- [ ] Brief demonstration of the application
- [ ] What you learned and the challenges you faced

---

## 4. Evaluation criteria and evidence

Status 2026-12-22: every artefact below exists except the video.

| # | Dimension (brief wording) | Evidence in the repo that addresses it |
|---|---|---|
| 1 | **Problem Solving & System Design**: clarity, logic and foresight of the architecture | System Design Document; `docs/open-questions.md` with recorded decisions; documented assumptions; NFR discussion (scale, concurrency, failure modes) |
| 2 | **Technical Execution**: quality, correctness and testing | Source code; tests mapped to REQ IDs, including concurrency (REQ-2.8) and persistence (REQ-3.2); OpenAPI spec; cURL examples that run; README build/run/test steps |
| 3 | **AI Engineering & Verification**: directing AI; verifying, debugging, owning the solution | `CLAUDE.md` (collaboration rules); `docs/ai-log.md` (what was delegated, produced, changed or rejected); README AI Collaboration Narrative; GenAI section of the design doc; git history of small reviewed steps |
| 4 | **Communication & Presentation**: clarity and professionalism of docs and video | README; design doc; these docs; video |
