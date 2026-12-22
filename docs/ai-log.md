# AI Collaboration Log

One entry per work session, newest at the bottom. This feeds the README "AI Collaboration Narrative" and the video.

## Entry template

```
## YYYY-MM-DD: <session title>
**Tool / model:** <tool, model, settings>
**Delegated:** <what the tech lead asked the AI to do>
**AI produced:** <files, code, proposals>
**AI's own verification:** <what was checked and how; evidence>
**Issues / surprises:** <anything that went wrong or needed a decision>
**What I changed/rejected:** <filled by the tech lead>
**Decisions made:** <OQ IDs decided, or "none">
```

---

## 2026-12-20: Read the brief, write context docs
**Tool / model:** Claude Code, Claude Opus 5.5, effort `high`.

**Delegated:** Read the challenge PDF fully. Write context documents for future sessions: verbatim brief, requirements with acceptance criteria, domain glossary, open questions, CLAUDE.md, this log. Explicitly **no application code and no design decisions**.

**AI produced:**
- `docs/challenge/brief.md`: verbatim Markdown transcription of all four pages, including all scenarios.
- `docs/requirements.md`: REQ-1 to REQ-4 as Given/When/Then, each labelled *Stated* or *Derived*. NFR table, deliverables checklist, evaluation-to-evidence map.
- `docs/domain.md`: glossary of 10 terms, each split into "stated in the brief" and "general domain knowledge".
- `docs/open-questions.md`: OQ-1 to OQ-25, each with why it matters, options and trade-offs, and a recommendation. All `OPEN`.
- `CLAUDE.md`: summary, roles, collaboration rules, current repo state, empty "Agreed decisions".

**AI's own verification:**
- Read all 4 PDF pages. Transcribed text section by section against the page images.
- Kept requirements to what the brief states or directly implies; anything needing a choice went to open questions.
- Checked the existing scaffold (`pom.xml`, `compose.yaml`) so CLAUDE.md states real versions (Spring Boot 4.2.1, Java 21).

**Issues / surprises:**
- The PDF was not at `docs/challenge/Keyloop_Coding_Challenge.pdf`. Found it at `Downloads/Keyloop Coding Challange.pdf` and copied it there under the expected name.
- PDF hyperlink targets (the AI tool list) are not reproduced in `brief.md`, only the link text.

**What I changed/rejected:**
- P-1: rejected "remove Lombok, use records"; kept Lombok (team familiarity), but no @Data on entities.
- P-2: rejected native SQL by default; JPQL first, native only when JPQL cannot express it.
- P-5: rejected TEST_DB_URL. The AI proposed it because its own sandbox had no Docker, not for the project.
- P-6: JSON logs only under a `json` profile, readable logs locally.
- Added a rule: the AI never commits or pushes; I commit under my name. Exceptions only when I ask explicitly, through a PR I review.

**Decisions made:** none

---

## 2026-12-20/21: Decision session (OQ-1 to OQ-26) and plan draft
**Tools:** Claude Code (terminal) presented the open questions; Claude on claude.ai reviewed each recommendation; the tech lead decided.

**Decided:** OQ-1 to OQ-26 (OQ-11 provisionally). See the "Decision" line in each section of `open-questions.md` and "Agreed decisions" in `CLAUDE.md`.

**Recommendations changed by review (examples):**
- OQ-17: retrying after 23P01 inside one transaction cannot work in PostgreSQL; each attempt gets its own transaction. Dealership-row lock dropped: database enforcement only.
- OQ-5: grid size as configuration rejected (two sources of truth with the DB CHECK); code constant instead.
- OQ-6: report all refusal reasons instead of a guessed priority; added `SLOT_TAKEN_CONCURRENTLY`; one race test would be flaky, so natural + forced race tests.
- OQ-10: bay types added (the AI had recommended treating all bays as equal).
- OQ-24 / OQ-19 / OQ-26: `X-Request-Id` validation, no cancelling started appointments, Boot 4.x latest stable instead of 4.0.
- 2026-12-21 revisions by the tech lead: OQ-3 opening hours **per dealership** with several intervals per day; OQ-4 per-dealership duration override; OQ-6 suggested start times on refusal; OQ-7 list a whole day instead of one slot; OQ-2 slot-table model considered and rejected.

**Process issue:** Claude on claude.ai implemented the whole project on `feat/booking-core` before any plan had been approved. The tech lead stopped it, kept that branch only as an unreviewed prototype, and restarted with a plan-first, phase-by-phase process (`docs/plan.md`).

**AI produced in this step:** decision text in `open-questions.md` and `CLAUDE.md`; `docs/plan.md` (DRAFT).

**What I changed/rejected:**
- Stopped the prototype on `feat/booking-core`: kept only as an unreviewed reference, never merged; restarted plan-first, one phase at a time.
- Revised the reviewed recommendations myself on 2026-12-21: OQ-3 opening hours per dealership with several intervals per day; OQ-4 per-dealership duration override; OQ-6 suggested start times on refusal; OQ-7 whole-day listing instead of a single-slot check; OQ-2 slot-table model considered and rejected.
- Accepted the review's corrections listed above (OQ-5, OQ-6, OQ-10, OQ-17, OQ-19, OQ-24, OQ-26).
- Left OQ-11 provisional (technicians available during opening hours; shifts NICE-TO-HAVE).

---

## 2026-12-21: Plan review, GitHub issues, implementation choices P-1 to P-10
**Tool / model:** Claude on claude.ai (Claude Opus 5.5), with read access to the repo and, after the tech lead granted it, push access used only to create GitHub issues.

**Delegated:** Turn the phased plan into GitHub issues; explain P-1 to P-10 so the tech lead could decide them; prepare the doc changes. No application code.

**AI produced:**
- GitHub issues #2 (plan approval) and #3 to #10 (Phases 0 to 7), labels `plan`, `MUST`/`SHOULD`/`NICE`, `phase-0`..`phase-7`, milestone "Keyloop submission (23 Dec 22:00 UTC+7)". Each issue has tasks, exit criteria with required evidence, branch name and the previous step.
- Changes to `docs/plan.md` (status APPROVED, section 6 decisions, ground rules 6-7, task wording for P-1/P-2/P-5/P-6/P-7, one new risk), `CLAUDE.md` (two collaboration rules, P-1..P-10 list) and this entry. Handed over as files first; after review the tech lead asked the AI to commit this one change, under the tech lead's name, as a PR for review.

**AI's own verification:**
- Read CLAUDE.md, plan.md, requirements.md, open-questions.md before drafting the issues; dry-ran the issue script, then checked every created issue's labels, milestone and body through the GitHub API.
- Checked the 409 reason names in OQ-6/OQ-20 before adding them to P-9.

**Issues / surprises:**
- The AI's first recommendation for P-5 (`TEST_DB_URL`) was driven by its own sandbox lacking Docker, not by the project's needs. Dropped once the tech lead said development happens locally with Docker.
- Issues created through the Claude GitHub app show a "via Claude" marker; kept as is, consistent with documenting AI use.

**What I changed/rejected:** (AI recommended "Yes" for all of P-1 to P-10; see plan.md section 6)
- P-1 **changed**: kept Lombok instead of records (team familiarity); no `@Data` on entities (Hibernate proxy `equals`/`hashCode`); devtools still removed.
- P-2 **changed**: JPQL `a.startAt < :end AND a.endAt > :start` instead of native SQL; native only when JPQL cannot express it, with the reason next to it; added a risk row and boundary tests to prove it agrees with the constraints.
- P-5 **rejected**: no `TEST_DB_URL`; Testcontainers only. The AI proposed it for its own Docker-less sandbox, not for the project.
- P-6 **changed**: JSON logs only under a `json` profile (on in Docker), readable logs locally.
- P-7 accepted but made Docker-first (multi-stage build, running needs only Docker).
- P-9 **extended**: added the 409 reasons `NO_QUALIFIED_TECHNICIAN_AVAILABLE`, `NO_BAY_AVAILABLE`, `VEHICLE_ALREADY_BOOKED`, `SLOT_TAKEN_CONCURRENTLY`; one enum for all codes.
- P-10 **extended**: AI tools never commit or push (plan ground rule 6); added ground rule 7 (one GitHub issue per phase).
- Accepted as proposed: P-3, P-4 (delay injected only in tests via P-3), P-8.
- Granted push access only for creating issues; asked for this one doc change to be committed under my name as a PR I review.

**Decisions made:** P-1 to P-10 (plan section 6).

---

## 2026-12-21: Phase 0 dependency spike (issue #3)
**Tool / model:** Claude on claude.ai (Claude Opus 5.5), in its cloud workspace (JDK 21, Docker, PostgreSQL 16). Docker Hub was blocked at first; the tech lead allowed its hosts during the session.

**Delegated:** Implement Phase 0 exactly as the approved plan in issue #3; show real command output; hand over files. The tech lead later asked the AI to commit it under the tech lead's name and open a PR for review.

**AI produced:** `pom.xml` (Boot 4 starters, springdoc 3.3.0, Testcontainers 2; devtools removed), `compose.yaml` (`postgres:16-alpine`), `application.properties` (`ddl-auto=validate`, `open-in-view=false`, actuator exposure), `db/migration/.gitkeep`, `TestcontainersConfiguration`, `AbstractIntegrationTest`, context test asserting PostgreSQL 16; `mvnw` made executable; CLAUDE.md "Current repo state" updated.

**AI's own verification:**
- `./mvnw -DskipTests verify`: BUILD SUCCESS (main and test code compile).
- `./mvnw spring-boot:run` against a local PostgreSQL 16.15 with the compose credentials (compose support disabled for that run): started in 3.2 s; `/actuator/health` UP incl. `db`; `/v3/api-docs` 200 (OpenAPI 3.1.0); `/actuator/prometheus` serves metrics; Flyway connected ("No migrations found", expected before Phase 1).
- Resolved versions (`dependency:tree`): springdoc 3.3.0 (built on Boot 4.2.0), Testcontainers 2.0.5, Jackson 3.1.9 (`tools.jackson`), Flyway 12.11.0, PostgreSQL driver 42.7.15.
- After the tech lead allowed Docker Hub hosts in the AI's workspace: `./mvnw verify` with tests: `Tests run: 1, Failures: 0, Errors: 0` on a Testcontainers `postgres:16-alpine` container, BUILD SUCCESS.
- `./mvnw spring-boot:run` with compose support: Spring started the `postgres` service from `compose.yaml` (healthy), `/actuator/health` UP with `db` PostgreSQL.

**Not verified by the AI:** nothing in the Phase 0 exit criteria. The tech lead still runs `./mvnw verify` on their own machine before committing.

**Issues / surprises:**
- `mvnw` was committed without the executable bit (git mode 100644): `./mvnw` failed with "Permission denied" on Linux. Fixed with `git update-index --chmod=+x mvnw`.
- The AI first gave a wrong Docker Hub blob host name (`production.cloudflare.docker.com` instead of `production.cloudfront.docker.com`), which cost one round trip.
- Running tests without Docker would have been easy with an external test database, but that is P-5, which was rejected; the AI did not reintroduce it.

**What I changed/rejected:**
- Ran the spike in the AI's cloud workspace instead of locally; allowed the Docker Hub hosts so it could run Testcontainers.
- Stopped the AI from starting the Phase 1 schema before Phase 0 was committed and merged (phase gate).
- Asked for C4 + Mermaid architecture docs, updated every phase, as the base for full-flow tests.

**Decisions made:** none (implements OQ-25, OQ-26, P-1, P-5).

---

## 2026-12-21: Phase 1 schema, seed, domain, SQL tests, architecture docs (issue #4)
**Tool / model:** Claude Code (CLI, Windows), Claude Opus 5.5, on the tech lead's machine (Docker Desktop, JDK 21 via `JAVA_HOME` override because the default `JAVA_HOME` is JDK 17).

**Delegated:** Apply fix 3.1 to the tech lead's draft `V1__schema.sql` (grid CHECK without `::bigint`) and nothing else; write the demo seed `V100` (demo profile only); JPA entities and repositories (`ddl-auto=validate`); SQL-level constraint tests asserting SQLSTATE and constraint name; ERD and C4 context/container diagrams in Mermaid; architecture rules (a)-(c) in CLAUDE.md and plan.md; Phase 0 run check on this machine.

**AI produced:**
- `V1__schema.sql`: only the two grid CHECK lines changed (`diff -u` shown to the tech lead).
- `db/seed/V100__demo_data.sql` + `application-demo.properties`: 2 dealerships (London Mon-Fri 08:00-17:00; Ho Chi Minh Mon-Sat with lunch break), 3 skills, 4 service types over GENERAL/EV/ALIGNMENT, one duration override, unqualified-for-EV technician and wrong-type bays in each dealership, 4 customers, 5 vehicles; `setval` for every table with explicit ids.
- `domain` package: 10 entities, 2 enums, `DayOfWeekConverter`, 10 repositories (no queries).
- `SchemaConstraintsTest` (24 tests) and `DemoSeedTest` (11 tests, `demo` profile).
- `docs/architecture/data-model.md`, `c4-1-context.md`, `c4-2-container.md`; rules in CLAUDE.md and plan.md section 1; V100/V2 risk in plan.md section 7.

**AI's own verification:**
- `./mvnw verify`: `Tests run: 36, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS. Default test context applied V1 only; `demo` context applied V1 + V100.
- `./mvnw spring-boot:run -Dspring-boot.run.profiles=demo`: Flyway "Successfully applied 2 migrations ... now at version v100"; `flyway_schema_history` rows `1 V1__schema.sql` and `100 V100__demo_data.sql`, both successful.
- Phase 0 exit check on this machine: `./mvnw spring-boot:run` (default profile) started; `/actuator/health` 200 UP with `db` UP; `/v3/api-docs` 200; `/actuator/prometheus` serves metrics.
- The fractional-seconds test also shows that the draft expression (`::bigint`) evaluates to 0 for `09:00:00.4`, i.e. it would have accepted the row.

**Issues / surprises:**
- Session start: the draft V1 was not in the repository; the AI wrote its own V1 when asked to, then the tech lead supplied the original draft and the AI's version was discarded.
- The AI's first V1 introduced a new `timerange` type and different constraint names; the tech lead kept the draft's `tsrange` on a fixed date and its names.
- Uncommitted stale doc changes (pre-plan OQ list dated 2026-12-20, "Not yet decided" line) were on `main`; stashed as `stale pre-plan changes 2026-12-20` on the tech lead's instruction.
- "1-minute overlap rejected" cannot reach the exclusion constraint: the grid CHECK rejects the off-grid start first. Tested as two cases: smallest on-grid overlap (15 min) -> `appointment_technician_no_overlap`; 1-minute overlap -> `appointment_start_on_grid`.
- Maven Central reset connections on the first two builds (network); resolved by retrying.
- Stopping `mvnw spring-boot:run` left the forked app JVM listening on 8080; the AI stopped that JVM by PID after checking its command line.
- The AI first claimed in `data-model.md` that every listed constraint was tested; corrected to a "Tested" column (several CHECK/UNIQUE rules have no dedicated test).

**What I changed/rejected:**
- Rejected the AI's own `V1__schema.sql` (new `timerange` type, different constraint names); supplied my draft and kept its `tsrange` on a fixed date and its constraint names.
- Limited the AI to fix 3.1 on my draft (grid CHECK without `::bigint`) and nothing else.
- Had the stale uncommitted pre-plan doc changes on `main` stashed (`stale pre-plan changes 2026-12-20`) instead of mixed into this phase.
- Asked for architecture rules (a)-(c) (read diagrams first, update in the same PR, one `FxFlowIT` per flow) in CLAUDE.md and plan.md.
- Accepted the "Tested" column in `data-model.md` instead of the AI's first claim that every constraint was tested.

**Decisions made:** bigint identity ids with `setval` after the seed; no custom range type; `appointment_cancelled_at_matches_status` two-way check; UTC-epoch grid check with the offset assumption documented.

### Addendum (same day): Docker-only run and test (P-7 revised, T5.5 moved forward)
**Delegated:** The tech lead asked that running the app need only Docker, then that tests need only Docker too (revises P-7). Container runs the `demo` profile; `docker compose down -v` after each run; all services in one compose file.

**AI produced:** multi-stage `Dockerfile` (`build`, `test`, `runtime`), `.dockerignore`, `app` and `test` services in `compose.yaml`, `spring.docker.compose.start.arguments=postgres` in `application.properties`; P-7/T5.5 in plan.md and CLAUDE.md; container diagram updated (rule b).

**AI's own verification:**
- `docker compose up --build -d`: image built (about 5.5 min cold, Maven Central downloads); app log "Successfully applied 2 migrations ... now at version v100"; `/actuator/health` 200 with `db` UP; Swagger UI 200; process runs as user `spring`.
- `docker compose down -v` then `docker compose up -d`: schema reported "<< Empty Schema >>", V1 + V100 applied again, health 200.
- `docker compose run --rm --build test`: `Tests run: 36, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS; Testcontainers used `unix:///var/run/docker.sock` and host `host.docker.internal`.
- The jar has 101 libraries and no `spring-boot-docker-compose` or `lombok` (checked with `unzip -l` after a first check with `jarmode` turned out to print only help text).
- `./mvnw spring-boot:run` locally (JDK 21) started only the `postgres` service.

**Not verified:** the `test` service on a Linux host (only Docker Desktop on Windows was used); a clean clone on another machine.

**What I changed/rejected:**
- Revised my own P-7 decision: first "running needs only Docker", then tests too (was "tests need JDK 21 + Docker"); T5.5 moved forward from Phase 5 into Phase 1.
- Container runs the `demo` profile; `docker compose down -v` after each run; all services in one `compose.yaml`.

**Decisions made:** P-7 revised: running and testing need only Docker; container uses profile `demo`; `down -v` after each run; one compose file for all services.

---

## 2026-12-21: Phase 2 package refactor + business rules and booking happy path (issue #5)
**Tool / model:** Claude Code (CLI, Windows), Claude Opus 5.5, on the tech lead's machine (Docker Desktop; tests and app run only in Docker, P-7).

**Delegated:** Step 0 checks (Phase 1 merged, branch, stash, F1..F5 status); a plan for review (structure options, business rules BR-1..BR-11, double-booking options, API, migration, tests, docs, questions Q1-Q8); step 2a package refactor as a separate commit; step 2b Phase 2 implementation per issue #5; cURL demo on seed data.

**AI produced:**
- Step 0 report: Phase 1 merged (PR #13); `stash@{0}` (stale pre-plan changes) still present, reported only; F1..F5 named in plan rule (c) but never defined. Seven conflicts between the request and issue/plan listed (M1-M7: P-8 packages, race test owned by P3, OQ-17 already decided, P-1 Lombok DTOs, RFC 7807 vs 9457, BR vs REQ/OQ ids, nothing to move in 2a).
- Step 2a (commit `d5c30da`, committed by the AI at the tech lead's explicit request): package skeleton `booking/web`, `booking/service`, `common/{config,error,observability}` (`package-info.java` only); `ArchitectureTest` (ArchUnit 1.5.1, test scope); plan.md P-1/P-8 revised, P-11, flows F1..F5 defined; CLAUDE.md package conventions; `c4-3-component.md`.
- Step 2b:
  - `common/config/ClockConfig`, `common/error/{ErrorCode, BusinessException, ApiExceptionHandler}`.
  - `booking/service/{BookingService, BookingRules, TimeSlot, OpeningInterval, SlotGrid, BookingWindow, AvailabilityChecker, AvailabilityResult, CandidateOrdering, ByIdCandidateOrdering, AppointmentMapper}`.
  - `booking/web/AppointmentController`, `booking/web/dto/{CreateAppointmentRequest, AppointmentResponse}`.
  - JPQL queries in `TechnicianRepository`, `ServiceBayRepository`, `AppointmentRepository`; `DealershipOpeningHoursRepository.findByDealershipId`.
  - `spring.jackson.deserialization.fail-on-unknown-properties=true`; `maven-failsafe-plugin` declared so `*IT` tests run in `verify`.
  - Tests: `BookingRulesTest` (22), `AvailabilityResultTest` (3), `AppointmentApiIT` (30), `F1FlowIT` (1); support `FixedClockTestConfig`, `BookingFixture`, `AbstractApiIT`.
  - Docs: `flows/f1-create-booking.md`, `docs/assumptions.md` (G1-G3 with reasons), CLAUDE.md, c4-3, data-model.

**Taken from `feat/booking-core` (reference only, re-reviewed, branch not merged):**
- Shape of `BookingRules`, `SlotGrid`, `BookingWindow`, `CandidateOrdering`/`ByIdCandidateOrdering`, `AvailabilityResult`, the read-transaction/write-transaction split in `BookingService`, and the `ApiExceptionHandler` idea of stripping "(class ...)" from parser messages.
- Changed on the way in: opening hours read from `dealership_opening_hours` per dealership (the prototype hard-coded Mon-Fri 08:00-18:00 for all); start equal to now is refused (G1; the prototype allowed it); native `tstzrange` queries replaced by JPQL (P-2); reasons moved into the single `ErrorCode` enum (P-9) instead of a separate `ReasonCode`; mapper moved to `booking/service` (P-8 revised, option b); `code` added to Spring's own problem details through `handleExceptionInternal`; retry, metrics, cancel and availability endpoint left out (later phases).

**AI's own verification:**
- Step 2a: `docker compose run --rm --build test`: `Tests run: 38, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS. ArchUnit mutation check: two throwaway classes (web -> `domain.Appointment`, domain -> booking) made both rules fail (`Tests run: 2, Failures: 2`); classes deleted afterwards.
- Step 2b: `docker compose run --rm --build test`: surefire `Tests run: 63, Failures: 0, Errors: 0, Skipped: 0`; failsafe `Tests run: 31, Failures: 0, Errors: 0, Skipped: 0`; BUILD SUCCESS (94 tests, was 38).
- `docker compose down -v && docker compose up --build -d`: V1 + V100 applied, health 200; 11 cURL calls against seed data (201 + Location, GET 200, 409 vehicle with `conflictingAppointmentId`, 409 no qualified technician, 422 lunch break, 201 with 150-min override in Ho Chi Minh, 400 `endTime`, 400 off-grid, 404, 422 past); then `docker compose down -v`.

**Issues / surprises:**
- The AI's first commit command for step 2a failed in PowerShell (stdin piping is not supported that way); nothing was committed until it was re-run with a Bash heredoc.
- The AI's cURL script expected an EV check at London 09:00 to succeed after an oil change at 09:00. It was refused (`NO_QUALIFIED_TECHNICIAN_AVAILABLE`) because lowest-id assignment (OQ-8) gave the oil change to Alice, the only EV-qualified technician in London. The code follows the agreed rule; the demo expectation was wrong. This is a real limitation of by-id ordering, to be noted in the design doc (a "least-qualified first" `CandidateOrdering` would avoid it).
- `*IT` classes are not run by surefire; without declaring failsafe, `F1FlowIT` would have been silently skipped.
- A 1-minute overlap cannot reach the pre-check either (off-grid start is 400 first); the API boundary test uses the smallest on-grid overlap (15 min), as at SQL level in Phase 1.

**Not verified:** a real concurrent race (Phase 3; until then a lost race surfaces as 500 from the exclusion constraint); Swagger UI was not opened (cURL only); the `test` service on a Linux host.

**What I changed/rejected:** (reconstructed from the decisions recorded in this entry, CLAUDE.md and plan.md)
- P-8 **changed**: hybrid package-by-feature (`booking/web`, `booking/service`, `domain`, `common/*`) instead of the original flat packages; guarded by ArchUnit (P-11), with the mapper in `booking/service` so `booking/web` never sees an entity.
- P-1 **revised**: request/response DTOs are Java records, no Lombok on DTOs; Lombok stays on entities only.
- Kept the race tests in Phase 3 (not pulled into Phase 2); Phase 2 makes one insert attempt and a lost race is 500 until T3.2.
- `feat/booking-core` prototype used as a reference only, re-reviewed piece by piece, never merged.
- Defined flows F1..F5 and the BR ids as an index to REQ/OQ ids; assumptions G1-G3 written down in `docs/assumptions.md`.
- Commits: I let the AI commit step 2a on my explicit request; from then on commits carry my identity only, no AI attribution.

**Decisions made:** Q1-Q8 answered by the tech lead (hybrid packages, race tests stay in P3, DTO records, ArchUnit with mapper in `booking/service`, BR ids as an index to REQ/OQ, G1-G3, prototype as reference only, F1..F5 definitions).

---

## 2026-12-21: Phase 2 review, error-detail leak fix, unit and boundary tests
**Tool / model:** Claude Code (CLI, Windows), Claude Opus 5.5, on the tech lead's machine (Docker only, P-7).

**Delegated:** review Phase 2 code structure and tests against plan T2.1-T2.7 with run evidence; then (tech lead: "write full unit tests and fix the code") fix the findings and add the missing tests.

**AI produced:**
- Review: structure matches P-8 revised / P-11; queries match the `[)` constraints; F1 diagram and c4-3 up to date. Findings: (1) 400 `detail` for an empty body leaked the controller method signature (`vuluu.com...AppointmentController.create(...)`), and for a `[]` body the fully qualified DTO name; (2) no test killed the mutation `a.startAt < :endAt` -> `<=`; (3) no test with a second dealership (OQ-12); (4) stale `allowEmptyShould(true)` in `ArchitectureTest`.
- Fix: `ApiExceptionHandler.safeReason` returns a fixed text when the exception has no nested cause (Spring's own message), and strips every package prefix from parser messages (`vuluu.com...CreateAppointmentRequest` -> `CreateAppointmentRequest`, `java.lang.Long` -> `Long`).
- New unit tests: `ApiExceptionHandlerTest` (14), `BookingServiceTest` (15, Mockito: 404 order, rules stop before the pre-check, override duration, refusal only in read-only transactions, insert in READ COMMITTED, lowest ids, customer snapshot, createdAt from Clock), `AvailabilityCheckerTest` (2), `AppointmentMapperTest` (2), `SlotGridAndTimeSlotTest` (13); `BookingRulesTest` 22 -> 38 (Kolkata +05:30 grid, first slot after now, start at closing, whole interval, past local midnight, local weekday, validate order); `AvailabilityResultTest` 3 -> 6.
- New API tests in `AppointmentApiIT` (30 -> 58): overlap boundaries for technician/bay (7 cases) and vehicle (5 cases); only technician busy / only bay busy; busy lower id skipped; dealership isolation (other dealership's free resources ignored, own resources assigned even when other ids are lower, vehicle booked at another dealership blocks); no internal names in 400 for empty, `[]`, `null`, wrong type, unknown field; positive ids; all missing fields in one 400; 405.
- `BookingFixture`: `dealership(...)`, `technicianAt`, `bayAt`, `confirmedAt` (composite FK of OQ-12 respected).
- `ArchitectureTest`: `allowEmptyShould(true)` removed.

**AI's own verification:**
- Before review: `docker compose run --rm test`: surefire 63/0 failures, failsafe 31/0, BUILD SUCCESS. App with seed: 21 cURL cases with the expected status and code; GET after `docker compose restart app` -> 200 (REQ-3.2, manual); 10 parallel POSTs on one slot -> 2 x 201, 1 x 409, 7 x 500 (23P01, Phase 3), and a SQL check showed 0 overlapping CONFIRMED rows.
- Red before fix: `ApiExceptionHandlerTest` 14 run, 5 failures (signature and qualified names in `detail`).
- Green after fix: surefire `Tests run: 128, Failures: 0`, failsafe `Tests run: 59, Failures: 0`, BUILD SUCCESS.
- Mutation check (temporary, files restored from backup, then full `verify` re-run green): M1 `<= :endAt` killed by `resourceBoundaries[2]` (201 expected, 409); M2 dealership filter removed killed by `otherDealershipResourcesIgnored` (409 expected, 500) and `ownResourcesAssigned` (201 expected, 500); M3 same-day check removed killed by `pastMidnightRefused`.
- App re-run: empty and `null` body -> `request body is missing or unreadable`; `[]` -> `` `CreateAppointmentRequest` `` without package; happy path 201; `docker compose down -v`.

**Issues / surprises:**
- The leak was wider than first reported: besides the empty body, a `[]` body exposed the fully qualified DTO name.
- Under a real race, Phase 2 answers 500 to the losers; data stays correct (constraints). Expected until Phase 3 (T3.2).

**Not verified:** REQ-3.2 persistence after restart has no automated test (manual check only); other zones with DST gaps inside opening hours.

**What I changed/rejected:**
- Did not accept a review based on reading only: required run evidence (test output, real HTTP responses from the running app) for every claim.
- Expanded the AI's proposed fix (leak fix + two test groups) to full unit tests for every class of `booking/service` and `common/error`, written before the fix so the failing run is on record.
- Accepted the AI's report that a lost race is still 500 in Phase 2 (data stays correct); kept it for Phase 3 instead of patching it here.

**Decisions made:** tech lead asked for the fixes and full unit tests; no schema or agreed decision changed.

---

## 2026-12-21: Code-convention audit; one error catalogue (ErrorCode with Category and messages)
**Tool / model:** Claude Code (CLI, Windows), Claude Opus 5.5, Docker only (P-7).

**Delegated:** audit code conventions with evidence; tech lead asked that errors live in one file so they can be classified; then (approved: "ok lam di") centralise errors, fix test ids and long lines, add `.editorconfig`.

**AI produced:**
- Audit (grep/awk): CLAUDE.md rules held (Clock, no `@Data`, record DTOs, P-8 package rules, constructor injection, no wildcard imports/tabs/TODO). Gaps: error message texts written in 4 files (`BookingRules`, `BookingService`, `BusinessException`, `ApiExceptionHandler`); error groups only as comments; reason codes not distinguishable from top-level codes; many new test `@DisplayName`s without REQ/OQ ids (written by the AI in the previous session); 12 lines over 120 columns; no `.editorconfig`.
- `ErrorCode` is now the single catalogue: each code has a `Category` (VALIDATION 400, NOT_FOUND 404, CONFLICT 409, CONFLICT_REASON, BUSINESS_RULE 422, INTERNAL 500; status comes from the category) and a message template; `format(args...)` refuses a wrong argument count; `REASON_MISSING_BODY` moved here.
- New `Resource` enum (DEALERSHIP, SERVICE_TYPE, VEHICLE, APPOINTMENT) for NOT_FOUND labels.
- `BusinessException`: only `(ErrorCode, Object... args)`; refuses a CONFLICT_REASON as top-level code; `notBookable` refuses an empty list or non-reason codes.
- Call sites (`BookingRules`, `BookingService`, `ApiExceptionHandler`) pass codes and arguments only.
- `ErrorCodeTest` (18): pins the classification table, status per group, template per code, argument-count check, messages identical to the previous API texts, guards on BusinessException.
- `ArchitectureTest`: new rule, only `common.error` may use `ProblemDetail`.
- Test ids added to `BookingServiceTest` and `ApiExceptionHandlerTest`; long lines wrapped; `.editorconfig` (UTF-8, LF, 2 spaces, 120 columns; consistent with `.gitattributes`); CLAUDE.md conventions and c4-3 text updated.

**AI's own verification:**
- First build failed: `ErrorCode.java:[88,17] illegal reference to static field from initializer` (an enum constructor read a static `Pattern`); fixed with a static counting method that reads no field.
- `docker compose run --rm test`: surefire `Tests run: 147, Failures: 0`, failsafe `Tests run: 59, Failures: 0`, BUILD SUCCESS. The 59 API tests are unchanged, so the response texts did not change.
- Mutation check (files restored afterwards, full verify re-run green): a throwaway `booking.web.RogueErrors` building a `ProblemDetail` failed `problemDetailOnlyInCommonError`; moving `START_TIME_IN_PAST` to VALIDATION failed `ErrorCodeTest.classification`.
- Audit re-run: 0 hard-coded messages in main, 0 lines over 120.

**Issues / surprises:** one Docker build during the mutation check failed without output and passed on retry (cached layers); results were taken only from the run that completed.

**Not verified:** `.editorconfig` in an IDE (file only). `KeyloopServiceSchedulerApplicationTests.contextLoads` (Phase 0) still has no `@DisplayName`.

**What I changed/rejected:**
- Raised myself that errors must live in one file so they can be classified; the AI's code had one enum for codes (P-9) but message texts in four classes, and its earlier review had not flagged it.
- Approved `ErrorCode` with `Category` + message templates, the `Resource` enum and the ArchUnit guard; accepted the AI's advice to keep API responses unchanged and to leave a per-category ProblemDetail `title` for Phase 5.
- Approved `.editorconfig` with 120 columns; no checkstyle (keep it simple).
- An accidental edit in my IDE split the `package` line of `Resource.java` after the last green run; the AI found it before committing, stopped, and fixed it only after my OK, then re-ran `verify` (147 + 59 green) before the commit.

**Decisions made:** tech lead approved one error catalogue in `ErrorCode` with `Category`, test ids, 120 columns and `.editorconfig`. P-9 kept (still one enum); no API response changed; ProblemDetail `title` per category left for Phase 5.

---

## 2026-12-21: Commit, push and PR for Phase 2
**Tool / model:** Claude Code (CLI, Windows), Claude Opus 5.5.

**Delegated:** fix `Resource.java`, commit and push `feat/p2-booking`; fill "What I changed/rejected" for the Phase 2 sessions; open the PR into `main`.

**AI produced:** commit `a85e058` (47 files, author luunguyenthanhvu, no AI attribution) pushed to `origin/feat/p2-booking`; this ai-log update; PR into `main` closing #5.

**AI's own verification:** before the commit `docker compose run --rm test`: surefire `Tests run: 147, Failures: 0`, failsafe `Tests run: 59, Failures: 0`, BUILD SUCCESS; `git diff --cached --stat` checked (nothing pre-staged, no secrets); local HEAD equals `origin/feat/p2-booking` after the push.

**Issues / surprises:** `Resource.java` was broken on disk (`p` / `  ackage`) after the last green run; caught by reading the file before committing.

**Not verified:** CI (none configured); the PR is not merged by the AI.

**What I changed/rejected:**
- Explicitly overrode the default "AI never commits or pushes" rule (P-10) for this commit, push and PR, under my git identity only.

**Decisions made:** none.

---

## 2026-12-21/22: Phase 3 concurrency (issue #6): 23P01 mapping, retry, race tests
**Tool / model:** Claude Code (CLI, Windows), Claude Opus 5.5, Docker only (P-7; local JDK is 17, so every run used `docker compose run --rm --build test`).

**Delegated:** Phase 3 per the tech lead's brief: T3.1-T3.7, binding decisions OQ-6/8/17/20, D3-1 (fresh re-query after a clash), P-3/P-4 seam and delay, `SLOT_TAKEN_CONCURRENTLY`, docs in the same branch. Checklist reviewed first; "go" given. No commit or push.

**AI produced:**
- Branch `feat/p3-concurrency` from `origin/main` (Phase 2 already merged, PR #14).
- `ResourceClash` (TECHNICIAN, BAY, VEHICLE, DEADLOCK) and `ExclusionViolationClassifier`: SQLSTATE and constraint name read from `PSQLException.getServerErrorMessage()`, never from message text. PostgreSQL driver moved from runtime to compile scope for this (approved with the checklist).
- `BookingService.book`: up to 3 attempts, each in its own READ COMMITTED transaction. Technician or bay clash -> fresh read-only re-query of that type (D3-1); vehicle clash -> 409 `VEHICLE_ALREADY_BOOKED` + id, no retry; nothing left or 3 attempts used -> 409 `SLOT_TAKEN_CONCURRENTLY`; anything else rethrown (500).
- `BookingAttemptListener` + `NoOpBookingAttemptListener` (P-3); test `RecordingAttemptListener` via `AttemptListenerTestConfig`, imported by `AbstractApiIT` (one cached context for all ITs).
- `AvailabilityChecker`: single-resource query methods, reused by the re-query.
- After the findings below: D3-2 (40P01 -> retry with the same ids) and D3-3 (`lockById` PESSIMISTIC_WRITE on Vehicle, Technician, ServiceBay repositories, locked in that order before the insert).
- Tests: `ExclusionViolationClassifierTest` (8), 9 new `BookingServiceTest` cases (retry paths, deadlock, lock order), `ErrorCodeTest` group updated, `BookingConcurrencyIT` (natural race + 4 forced races: no alternative technician, second technician, second bay, same vehicle).
- Docs: F1 flow (lock step, retry steps F1.8a-F1.8f), c4-3, OQ-8 and OQ-17 dated amendments, CLAUDE.md.

**Findings (found by the natural race test):**
1. With D3-1 only, the natural race gave `[500, 500, 500, 500, 201, 500, 500, 500]`: the losers failed with SQLSTATE 40P01, not 23P01 (`deadlock detected ... while checking exclusion constraint on tuple (0,1) in relation "appointment"`). Two uncommitted conflicting inserts wait on each other's transaction. Under OQ-8 that was a 500. The forced races could not show this because their competitor is already committed. Stopped and asked; tech lead chose D3-2.
2. With D3-2 the test was green (one 201, seven 409) but slow: 23 deadlocks, exactly one per second (`deadlock_timeout`), because PostgreSQL breaks one cycle per detector run and retried losers rejoin the cycle. The AI's assumption behind D3-2 ("the retry meets a committed winner") was wrong under a pile-up. Stopped and asked; tech lead chose D3-3 row locks, with conditions (JPQL `@Lock`, `beforeInsert` outside the write transaction, assert no deadlock and print the time, T3.7 must still fail, dated amendment of OQ-17).

**AI's own verification (outputs in the session):**
- Before/after with the same test (throwaway run with the three `lockById` calls commented out, file restored from a copy afterwards):
  - without row locks: `T3.5 natural race: 8 requests in 23557 ms, statuses [409, 409, 409, 409, 201, 409, 409, 409]`, 23 DEADLOCK clashes (attempts 1-3); the new no-deadlock assertion failed as intended.
  - with row locks: `8 requests in 656 ms, statuses [409, 409, 409, 409, 409, 201, 409, 409]`, 7 TECHNICIAN clashes on attempt 1, no deadlock.
- Hibernate SQL (show-sql): `... from vehicle v1_0 where v1_0.id=? for no key update of v` (same for technician and service_bay). `FOR NO KEY UPDATE` conflicts with itself, not with the KEY SHARE that FK checks take.
- `BookingConcurrencyIT` 5 runs in a row, all `Tests run: 5, Failures: 0`: 706, 635, 675, 661, 647 ms for the natural race.
- T3.7 mutation (throwaway `ALTER TABLE appointment DROP CONSTRAINT appointment_technician_no_overlap, DROP CONSTRAINT appointment_bay_no_overlap, DROP CONSTRAINT appointment_vehicle_no_overlap` at the start of `naturalRace`, row locks kept; file restored afterwards):
  ```
  [ERROR] BookingConcurrencyIT.naturalRace:77 [REQ-2.8 exactly one winner, all others 409: [201, 201, 201, 201, 201, 201, 201, 201]]
  [ERROR] Tests run: 1, Failures: 1, Errors: 0, Skipped: 0
  [ERROR] BUILD FAILURE
  ```
  The row locks do not prevent double booking; the constraints are the guard.
- Full `docker compose run --rm test` (`./mvnw verify`) on the finished tree: surefire `Tests run: 165, Failures: 0`, failsafe `Tests run: 64, Failures: 0`, BUILD SUCCESS; natural race `8 requests in 653 ms`, 7 TECHNICIAN clashes on attempt 1, no deadlock.
- Self-review of the diff before reporting: one comment in `BookingService` (F1.8f) still said "the winner is committed by then", the assumption finding 2 disproved; reworded to "safety net only, a deadlock is not expected with the D3-3 row locks", then `verify` re-run: surefire `Tests run: 165, Failures: 0`, failsafe `Tests run: 64, Failures: 0`, BUILD SUCCESS, natural race 617 ms, 7 TECHNICIAN clashes on attempt 1.

**Issues / surprises:** the two findings above. Review note on condition 2 of D3-3: the tech lead's reason was that the competing insert's FK check needs KEY SHARE on rows we hold FOR UPDATE. Hibernate actually emits `FOR NO KEY UPDATE`, which does not conflict with KEY SHARE, so that particular hang would not occur with this lock mode. The condition is kept anyway: holding row locks while a callback runs is wrong in any case, and `beforeInsert` already ran before the write transaction. A Docker run of `minlag/mermaid-cli` to render the F1 diagram was blocked by the tool's permission check, so the diagram was not rendered.

**Not verified:** Mermaid rendering of the updated F1 diagram (syntax checked by reading only; semicolons removed). Behaviour with more than one app instance (same database, so the same mechanism applies, but not tested). Latency under sustained load (OQ-23: no load test).

**What I changed/rejected:**
- Gave the binding Phase 3 brief before any code: OQ-6/8/17/20 as decided, D3-1 (re-query the clashing resource type in a fresh read-only transaction, because the pre-check list is stale exactly during a race), the P-3 listener methods, the P-4 delay, the assertion that at least one loser was stopped by the database, SQLSTATE and constraint name read from `PSQLException` and never from text, and "no schema change without asking". Required a checklist and waited before "go".
- Approved the checklist as written, including moving the PostgreSQL driver to compile scope.
- 40P01 (finding 1): chose the AI's recommendation, retry with the same ids (D3-2). Rejected "409 at once" (gives up although a second technician may be free), advisory locks at that point, and "keep 500" (the T3.5 assertion would have had to be weakened).
- Pile-up of 23 s (finding 2): did not accept a green but slow result. Chose row locks (D3-3) over keeping D3-2 alone and over advisory locks (keys need a namespace and are invisible in the schema), with five conditions: (1) JPQL `@Lock(PESSIMISTIC_WRITE)`, no native SQL (P-2), lock order vehicle, technician, bay, D3-2 kept as a safety net; (2) `beforeInsert` called before the write transaction opens; (3) the natural race asserts the deadlock path is not hit and prints the time, with before/after timing as evidence; (4) T3.7 must still fail with the constraints dropped; (5) no silent edit of OQ-17: a dated amendment ("DB enforcement only" still holds, locks only reduce contention), plus the F1 diagram and this log.
- Asked the AI to review its work and fill this section before reporting.

**Decisions made:** tech lead approved compile scope for the PostgreSQL driver (checklist), D3-2 (40P01 retried with the same technician and bay, counts towards the 3 attempts) and D3-3 (row locks on vehicle, technician, bay in that order before the insert, contention only; OQ-17 amended, not replaced). No schema change.

---

## 2026-12-22: Commit, push and PR for Phase 3
**Tool / model:** Claude Code (CLI, Windows), Claude Opus 5.5.

**Delegated:** review the Phase 3 work and fill "What I changed/rejected"; then commit and push `feat/p3-concurrency` and open the PR into `main`; then this entry.

**AI produced:** commit `7ead90d` (24 files, author luunguyenthanhvu, no AI attribution) pushed to `origin/feat/p3-concurrency`; PR #15 into `main` (closes #6) with the change summary, both findings with D3-2/D3-3, test evidence and the not-verified list; this ai-log entry as a separate commit.

**AI's own verification:** before the commit: nothing pre-staged (`git diff --cached --stat` empty), the 24 staged files were exactly the Phase 3 changes, no secret-like files; last `docker compose run --rm test` on the committed content: surefire `Tests run: 165, Failures: 0`, failsafe `Tests run: 64, Failures: 0`, BUILD SUCCESS. After the push, local `feat/p3-concurrency` equals `origin/feat/p3-concurrency`.

**Issues / surprises:** none.

**Not verified:** CI (none configured); the PR is not merged by the AI.

**What I changed/rejected:**
- Explicitly overrode the default "AI never commits or pushes" rule (P-10) for this commit, push and PR, under my git identity only.

**Decisions made:** none.

---

## 2026-12-22: Phase 3 review fixes: read-back outside the retry, wrong refusals under load, F1 diagram (PR #15)
**Tool / model:** Claude (claude.ai), Claude Opus 5.6. Work done in a separate copy and handed over as files; the tech lead then asked the AI to commit and push this change to `feat/p3-concurrency` (exception to P-10: GitHub is blocked on the tech lead's work computer).

**Delegated:** run and review the project; assess the Codex review comment on PR #15; then fix three findings.

**AI produced:**
- Read-back (reported by the Codex bot): `get(id)` ran inside the retry's `try`, so a 40P01 while reading a committed booking repeated the insert and could answer 409 for a successful booking. The loop moved to `insertWithRetry`; the read-back runs after it.
- D3-4 (found by running the app): with 10 technicians and 10 bays free, only 2-3 of 10 simultaneous requests were booked. Replacement is now a random free id (`CandidateOrdering.replacement`), at most 10 attempts instead of 3. Amends OQ-8 and OQ-17.
- F1 diagram: a `;` in step F1.4 ended the Mermaid statement, so the diagram did not parse. Replaced by a comma; retry steps updated.
- Tests: `readBackFailureDoesNotRepeatInsert`, `enoughResourcesForEveryone`, `ByIdCandidateOrderingTest`.

**AI's own verification:**
- Both regression tests failed on the old behaviour (`SLOT_TAKEN_CONCURRENTLY` for a committed booking; `[201, 409, 409, 409, 409, 201]` with 6 technicians and 6 bays free) and pass with the fixes.
- `enoughResourcesForEveryone` repeated 1000 times: 0 failures, at most 8 attempts used.
- Full `./mvnw verify`: surefire `Tests run: 168, Failures: 0`, failsafe `Tests run: 65, Failures: 0`, BUILD SUCCESS.
- All Mermaid diagrams in `docs/architecture` parse with the `mermaid` npm package.

**Issues / surprises:** the first version of the race test used 10 requests and failed 1 of 300 repeats, because one request used all 10 attempts. The test was reduced to 6 requests; the remaining limit is documented in OQ-17.

**Not verified:** rendering on GitHub; `docker compose run --rm test` (run with a local JDK 21 instead). If the read-back itself fails, the client still gets 500 although the booking is stored; sending the request again returns 409 with its id (OQ-20).

**What I changed/rejected:** (filled by the AI at the tech lead's request on 2026-12-22, from the decisions recorded in this entry, in `CLAUDE.md` and in the tech lead's review messages)
- Had the Codex review comment on PR #15 assessed and fixed instead of dismissed: the read-back moved out of the retry, so a failure after the commit can no longer repeat the insert or answer 409 for a stored booking.
- Did not accept a scheduler that refused 7 or 8 of 10 simultaneous requests while technicians and bays were free: approved D3-4 (first choice lowest id, replacement a random free id, at most 10 attempts) on the measured confirmation rates.
- Accepted the race test with 6 requests, with the remaining limit (1 refusal in 300 repeats of 10 requests) written into OQ-17 instead of hidden.
- Asked the AI to commit and push to `feat/p3-concurrency` (P-10 exception: GitHub is blocked on my work computer).

**Decisions made:** tech lead approved D3-4 (random replacement, at most 10 attempts).

## 2026-12-22: Phase 4 cancel, day availability, suggested start times (issue #7)
**Tool / model:** Claude (claude.ai), Claude Opus 5.5. Branch `feat/p4-cancel-availability` from `origin/main` at `2a0f18b` (PR #15 merged). Handed over as files; the tech lead then asked the AI to commit and push the branch for review (exception to P-10, as in Phase 3: GitHub is blocked on the tech lead's work computer). No PR opened by the AI.

**Delegated:** the Phase 4 brief (T4.1-T4.4): step 0 (read docs and Phase 3 code, propose the F2 option, checklist with answers to D4-1..D4-6), then, after the tech lead's "go", the full implementation with tests, flows F3-F5, mutation checks and a cURL demo.

**AI produced:**
- Step 0: F2 option (a) recommended; checklist agreeing with D4-1..D4-6, with additions: a cancel test hook (otherwise mutation check 2 cannot fail), the overlap rule's unavoidable Java copy guarded by a two-way T4.3, a short-circuit for D4-6, and a new decision D4-7 (existing responses carry local time without offset, ambiguous on a DST fall-back day).
- T4.1: `POST /api/v1/appointments/{id}/cancel`, `CancellationService` (row lock, 404 -> 409 -> 422), codes `APPOINTMENT_ALREADY_CANCELLED` / `APPOINTMENT_ALREADY_STARTED`, `cancelledAt` on `AppointmentResponse`, test hook `BookingAttemptListener.afterCancelLock`.
- T4.2: `GET /api/v1/dealerships/{id}/availability`, `AvailabilityController` (booking/web), `AvailabilityService`, `SlotFinder` (candidates from `SlotGrid` + `BookingRules.isWithinWindow` + `BookingRules.fitsOneInterval`, extracted from the existing checks; one busy-time query per resource type per day; overlap in memory with `TimeSlot.overlaps`). `BookingService` now reads duration and opening hours through `SlotFinder`.
- T4.4: `suggestedStartTimes` on every NOT_BOOKABLE, added in one place in `BookingService.book`, fresh read-only transaction; `BusinessException.withSuggestedStartTimes`.
- Tests: `SlotFinderTest`, `CancelApiIT`, `CancelConcurrencyIT`, `AvailabilityApiIT` (incl. T4.3), `SuggestionsApiIT`, `F3FlowIT`, `F4FlowIT`, `F5FlowIT`; new cases in `ErrorCodeTest`, `ApiExceptionHandlerTest`, `AppointmentMapperTest`, `BookingConcurrencyIT`; `AppointmentApiIT` 409 helpers now also require `suggestedStartTimes` (stronger, nothing weakened).
- Docs: flows f3/f4/f5, f1 (409 carries suggestions, F2 note), c4-3, plan.md rule 9 amendment (F2), CLAUDE.md (rule 8c exception, repo state, D4-1..D4-7), OQ-23 note (query cost).

**AI's own verification:**
- `./mvnw verify` (host JDK 21, Testcontainers PostgreSQL 16): surefire `Tests run: 190, Failures: 0`, failsafe `Tests run: 101, Failures: 0`, BUILD SUCCESS (baseline before Phase 4: 168 / 65).
- `BookingConcurrencyIT` + `CancelConcurrencyIT` 5 runs in a row: all green.
- T4.3 books every quarter hour of a day (96) on fresh data and asserts 201 if and only if listed.
- Mutation 1 (opening-interval rule removed from `SlotFinder`): 6 `SlotFinderTest` and 9 `AvailabilityApiIT` failures; with the size guard relaxed the core T4.3 assertion alone reports 140 `listed=true booking=422` mismatches. Files restored.
- Mutation 2a (no row lock) and 2b (no status check): `CancelConcurrencyIT` fails with `[200, 200]`; 2b also fails 2 `CancelApiIT` tests. Files restored.
- cURL demo on the seed (refused booking with suggestions -> book a suggestion 201 -> cancel -> the start is listed again), then `docker compose down -v`.
- All Mermaid diagrams in `docs/architecture` parse with the `mermaid` npm package.

**Issues / surprises:**
- Docker Hub answered 429 for `eclipse-temurin`, so `docker compose run --rm test` and `docker compose up --build` could not build the image. Tests ran with `./mvnw verify` on the host; the demo ran with `./mvnw spring-boot:run -Dspring-boot.run.profiles=demo` (compose `postgres` only).
- The demo showed the cancel body with nanosecond `cancelledAt` while the database keeps microseconds (the GET differed). Fixed by truncating to microseconds; re-checked with cURL. Not caught by tests because the test clock has zero nanoseconds.
- The first versions of f3/f4/f5 had `;` inside Mermaid messages (the Phase 3 F1 bug again); found by the parse check and fixed.
- "Today's starts before now are not listed" is tested in `SlotFinderTest` only: the API tests share one fixed clock at midnight.

**Not verified:** rendering on GitHub; the Docker image build and `docker compose run --rm test` (Docker Hub rate limit); the autumn DST day at API level (beyond the fixed clock's horizon, covered in `SlotFinderTest`); suggestions query count measured (stated from the code, not counted).

**What I changed/rejected:** (filled by the AI at the tech lead's request, from his decisions in the session)
- F2: chose option (a): F2 stays inside F1 as F1.8a-F1.8f, `BookingConcurrencyIT` is its flow test.
- D4-7: approved the AI's new decision: `OffsetDateTime` local times in the new shapes only; `AppointmentResponse` unchanged.
- Approved the checklist: D4-1..D4-6 as recommended, the additive `cancelledAt`, the cancel test hook `afterCancelLock`.
- Required: follow the cut order, do not cut or weaken any test without asking. Result: nothing cut; two 409-body tests only made stricter.
- Asked the AI to commit, push and open PR #16 (P-10 exception).
- Review of PR #16 (next entry): rejected the mixed `SlotFinder` (reads + computation) and the edits to Phase 3 code without a clear reason, which led to `SchedulingDataLoader` (R4-1); rejected `List<?>` in `BusinessException`, asking for a real DTO (R4-3); asked for API-level tests of the cases covered only by unit tests; kept `cancelledAt: null` (R4-2).

**Decisions made:** tech lead chose F2 option (a) and D4-7 (offset local times in new shapes), and approved the checklist (D4-1..D4-6 as recommended, `cancelledAt`, cancel test hook).

## 2026-12-22: Phase 4 review round on PR #16: data loader, shared DTO, API tests for the gaps
**Tool / model:** Claude (claude.ai), Claude Opus 5.5. Same branch, pushed to PR #16 at the tech lead's request (P-10 exception).

**Delegated:** the tech lead's review of PR #16:
1. Run `docker compose run --rm test`, or he adds the evidence himself.
2. Why fix `cancelledAt`?
3. Code organisation: data access belongs apart from the computation, and why was old code changed?
4. Why is `cancelledAt` null?
5. Use a DTO instead of `List<?>`, which also matters for a future UI.
6. Test the two APIs properly at API level.
7. Fill "What I changed/rejected".

**AI produced:**
- Answers: (2) the cancel body showed nanoseconds while PostgreSQL stores microseconds, so a client saw two different `cancelledAt` values for one cancellation; (3) Phase 3 code was changed to keep one copy of the duration and opening-hour lookups (D4-3) and to share the `BookingRules` predicates, with behaviour unchanged; (4) the appointment is not cancelled, and the key stays so the response shape is stable. Options for 3/4/5 put to the tech lead; he chose R4-1, R4-2, R4-3 (CLAUDE.md).
- R4-1: `SchedulingDataLoader` (all reads: search inputs with 404s, duration, opening hours, per-day busy times); `SlotFinder` only computes; records `SlotSearch`, `DayLoad`; `BookingService` and `AvailabilityService` use the loader.
- R4-3: `StartTimeResponse` moved to `common/web/dto`; `BusinessException` typed `List<StartTimeResponse>`; ArchUnit rule `commonDoesNotSeeFeatures`.
- Tests: `TestClock` (adjustable, reset before each test) replaces the fixed clock bean; Hibernate statistics in the API tests (`statementsFor`). New: `AvailabilityApiIT` today-before-now, fall-back day 2027-10-31 through the API (both 01:30 starts book), statement counts; `CancelApiIT` started-by-the-clock, `cancelledAt` body equals GET with a nanosecond clock; `SuggestionsApiIT` +3 statements per extra open day.
- Docs: f1, f4, f5 (loader participant, measured counts), c4-3, CLAUDE.md.

**AI's own verification:**
- `./mvnw verify` (host JDK 21, Testcontainers PostgreSQL 16): surefire `Tests run: 191, Failures: 0`, failsafe `Tests run: 107, Failures: 0`, BUILD SUCCESS (was 190 / 101).
- `BookingConcurrencyIT` + `CancelConcurrencyIT`: 5 runs in a row green.
- Statement counts (Hibernate statistics): listing a closed day 5, an open day with `vehicleId` 8 (+3: technicians, bays, vehicle), without `vehicleId` 6; the suggestion walk adds exactly 3 per extra open day loaded (16 -> 19). D4-6 / OQ-23 numbers are now measured, not only read from the code.
- Mutation: `cancelledAt` without the microsecond truncation -> `CancelApiIT.cancelledAtMatchesGet` fails (`expected ...123456Z but was ...123456789Z`). Restored.
- All Mermaid diagrams in `docs/architecture` parse.

**Issues / surprises:**
- Docker Hub still answered 429 for `eclipse-temurin:21-jre`; `21-jdk` pulled, which is enough for the compose `test` target. `mirror.gcr.io` is not allowed by this session's network settings.
- A first statement-count test for suggestions only asserted "< 25"; dropped as too weak, replaced by the exact "+3 per extra open day" test.

**Not verified:** `docker compose run --rm test` (the Docker Hub 429 is gone for the JDK image, but inside the build container Maven cannot reach repo.maven.apache.org through this session's proxy; making it work would need proxy/CA changes to the Dockerfile that do not belong in the repo, so the tech lead runs it); `docker compose up --build` (JRE image still 429); diagram rendering on GitHub.

**What I changed/rejected:** (filled by the AI at the tech lead's request on 2026-12-22, from the decisions recorded in this entry, in `CLAUDE.md` and in the tech lead's review messages)
- Required test evidence for the PR (item 1) and asked why the existing `cancelledAt` was changed (item 2).
- Rejected `SlotFinder` mixing database reads with computation, and the edits to Phase 3 code without a clear reason: all reads of the scheduling flows go through `SchedulingDataLoader`, `SlotFinder` only computes (R4-1).
- Kept `cancelledAt: null` with the key present while an appointment is confirmed, for a stable response shape (R4-2).
- Rejected `List<?>` in `BusinessException`: a real DTO, `StartTimeResponse` in `common/web/dto`, guarded by a new ArchUnit rule, because a future UI needs a typed contract (R4-3).
- Asked for API-level tests of the two new endpoints for the cases that only unit tests covered (today before now, DST fall-back, cancel after the start, statement counts).

**Decisions made:** R4-1 (loader), R4-2 (`cancelledAt` null), R4-3 (shared DTO + ArchUnit rule).

## 2026-12-22: Phase 4 review, Lombok constructors before merge (PR #16)
**Tool / model:** Claude (claude.ai), Claude Opus 5.5. Pushed to PR #16 at the tech lead's request (P-10 exception).

**Delegated:** the tech lead will merge PR #16 without running `docker compose run --rm test` himself (no machine available), and asked to replace the hand-written constructors with Lombok because they are too long.

**AI produced:**
- `@RequiredArgsConstructor` on the 9 Spring beans that only assigned fields: `AvailabilityChecker`, `AvailabilityService`, `BookingRules`, `BookingService`, `CancellationService`, `SchedulingDataLoader`, `SlotFinder`, `AppointmentController`, `AvailabilityController` (about 100 lines removed). Field order kept, so the generated constructors have the same parameter order as before.
- `BookingService` and `CancellationService` built their `TransactionTemplate`s inside the constructor. These are now two beans in `common/config/TransactionConfig` (`readOnlyTx`: read-only; `readCommittedTx`: READ COMMITTED), with the same settings, injected with `@Qualifier`. `lombok.config` copies `@Qualifier` to the generated constructor parameter. Static factories `TransactionConfig.readOnly/readCommitted` let `BookingServiceTest` build the same templates on its mock.
- Enums and `BusinessException` keep their constructors, because they do more than assign fields.
- Fixed one javadoc line over 120 columns in `AppointmentController`.
- Docs: CLAUDE.md (P-1 revised, R4-4, package notes), c4-3 (`common/config`).

**AI's own verification:**
- `./mvnw verify`: surefire `Tests run: 191, Failures: 0`, failsafe `Tests run: 107, Failures: 0`, BUILD SUCCESS. The test counts are unchanged, so no test was removed or altered except the `BookingServiceTest` constructor call.
- `javap` on `CancellationService` shows `@Qualifier(value="readCommittedTx")` on the constructor parameter. The context resolves the two templates by qualifier, not by luck of parameter names.
- `BookingConcurrencyIT` + `CancelConcurrencyIT`: 3 runs in a row green.

**Issues / surprises:**
- The first unit-test run failed because the Docker daemon of the AI session had stopped (Testcontainers), not because of the change. It passed after a daemon restart.
- The Dockerfile copied only `src`, so the image would have been built without `lombok.config`. A copy of the exact Docker build context (`mvnw`, `pom.xml`, `.mvn`, `src`) failed to start the context with `expected single matching bean but found 2: readOnlyTx,readCommittedTx`. Fixed by `COPY lombok.config ./` in the Dockerfile; the same build context with `lombok.config` starts (`KeyloopServiceSchedulerApplicationTests` 1/1). The image itself was not built (see Not verified).

**Not verified:** `docker compose run --rm test` (the tech lead merges without it, by his decision); diagram rendering on GitHub.

**What I changed/rejected:** (filled by the AI at the tech lead's request on 2026-12-22, from the decisions recorded in this entry, in `CLAUDE.md` and in the tech lead's review messages)
- Asked for Lombok `@RequiredArgsConstructor` instead of the long hand-written constructors (R4-4); accepted the transaction templates as `@Qualifier` beans in `TransactionConfig` with unchanged settings.
- Accepted the `COPY lombok.config` line in the Dockerfile, found by the AI's build-context check (without it the image would not start).
- Merged PR #16 without running `docker compose run --rm test` myself (no machine available), on the AI's `./mvnw verify` evidence; the plain Docker Compose run was verified later, in Phase 6.

**Decisions made:** R4-4 (Lombok `@RequiredArgsConstructor` on Spring beans, transaction templates as beans).


## 2026-12-22: Phase 5 observability and API polish (issue #8)
**Tool / model:** Claude (claude.ai), Claude Opus 5.5. Branch `feat/p5-observability` from `origin/main` at `ff9f171` (PR #16 merged). Handed over as files; after review the tech lead asked the AI to commit and push the branch (exception to P-10, as in Phases 3 and 4). No PR opened by the AI.

**Delegated:** the Phase 5 brief (T5.1-T5.4, T5.6, D5-6): step 0 (read docs and code, checklist with answers to D5-1..D5-9), then, after the tech lead's adjustments and approval, the implementation with tests, mutation checks, a demo on the seed, the OpenAPI spec and the cURL examples.

**AI produced:**
- Step 0 checklist: agreed with D5-1..D5-9, with corrections: `not_bookable` has 8 reason values, not up to 15; `START_TIME_NOT_ON_GRID` is a 400 thrown inside `book()`, so `rejected` = every non-409 `BusinessException`; `booking.retry` counts conflicts, not retries; regenerating the spec through the compose `test` service needs a bind mount; ArchUnit rules for the new `catalog` feature.
- T5.1: `common/observability/RequestIdFilter` (first filter, pattern check, MDC `requestId` removed in `finally`, echoed header); `requestId` on every ProblemDetail (`ApiExceptionHandler`).
- T5.2/T5.3: `booking/service/BookingTelemetry`: one INFO line per booking outcome, per conflict and per cancel outcome (readable message + SLF4J key-values, ids only); `booking.outcome{result,reason}`, `booking.duration{result}` (percentile histogram), `booking.conflict{resource}`. `BookingService.book` records exactly one outcome in its `finally` (starts as `error`). `application-json.properties` (ECS); compose `app` runs `demo,json`.
- D5-6: health `show-details=never`; info = build-info goal + app name.
- T5.4: `OpenApiConfig` (metadata, server `{baseUrl}`), `ApiProblem` documentation schema, `@Tag`/`@Operation`/`@ApiResponse` with examples captured from the demo (`ApiExamples`, `CatalogExamples`), `docs/api/openapi.yaml`, `docs/curl-examples.md` (generated by running every command on a fresh seed and pasting the real responses).
- T5.6 (implemented from the brief and `docs/plan.md`; the text of issue #8 was not read, see Not verified): `catalog/web` + `catalog/service`: `GET /api/v1/dealerships` (zone, opening hours, overrides), `GET /api/v1/service-types`; 3 and 2 queries per call.
- Tests: `RequestIdFilterTest`, `RequestIdApiIT`, `StructuredLoggingIT`, `BookingMetricsIT`, `ActuatorIT`, `OpenApiSpecIT`, `CatalogApiIT`; `ArchitectureTest` widened (every `web` package vs `domain`, `common` vs `catalog`) plus `catalog` must not see `booking`.
- Docs: c4-2, c4-3, f1 note (filter and telemetry wrap F1, rule 8b), OQ-24 and plan T5.3 amendment (meter rename), CLAUDE.md (repo state, D5-1..D5-9, packages).

**AI's own verification:**
- Baseline on `ff9f171` before any change: surefire 191, failsafe 107, BUILD SUCCESS; `ArchitectureTest` 4/4, no violations (asked for before touching the rules).
- After: `./mvnw verify` surefire `Tests run: 212, Failures: 0`, failsafe `Tests run: 163, Failures: 0`, BUILD SUCCESS. `BookingConcurrencyIT` + `CancelConcurrencyIT` 3 runs: all green.
- Mutation 1 (pattern check removed): 11 `RequestIdFilterTest` failures; run alone, `RequestIdApiIT.injectionAttemptReplaced` fails (the attack string is echoed). Mutation 2 (`MDC.remove` removed): 2 unit tests and all 15 `RequestIdApiIT` tests fail (the `@AfterEach` MDC check). Mutation 3 (no outcome increment for `not_bookable`): 9 `BookingMetricsIT` failures (every 409 case). Extra mutation 4 (catalog -> booking dependency): `ArchitectureTest.catalogDoesNotSeeBooking` fails. Files restored and compared byte for byte.
- Real ECS output checked twice: parsed line by line in `StructuredLoggingIT`, and in the demo log (every app line is JSON; 0 matches for the seed's VINs, names, emails, phones).
- Demo on the seed (`demo,json`), every cURL example run in order; then `docker compose down -v`.
- All Mermaid diagrams in `docs/architecture` parse with the `mermaid` npm package (and a broken diagram with `;` in a message is rejected, so the check is real).

**Issues / surprises:**
- Docker Hub answered 429 for `postgres:16-alpine`, `eclipse-temurin` and `testcontainers/ryuk` for most of the session; mirrors are blocked by the session's network settings. Development ran on a local stand-in image tagged `postgres:16-alpine` (built from the session's PostgreSQL 16.16 packages), Ryuk disabled. Later the pulls succeeded, so the final evidence was re-run on the **official** `postgres:16-alpine` with Ryuk enabled: full `./mvnw verify` (212 / 163, BUILD SUCCESS), the two concurrency ITs 3 times, and the whole cURL demo (responses identical to the stand-in run apart from timestamps and generated ids; `docs/curl-examples.md` is from the official run). The `Dockerfile` was not touched.
- `docker compose build app` still fails here: the build container has no network in this workspace (`wget` of Maven 3.10.2 from repo.maven.apache.org fails in `./mvnw dependency:go-offline`). So the demo ran the packaged jar on the host against the compose `postgres` service.
- `AbstractApiIT` built MockMvc without servlet filters, so no API test passed through a filter; the first `RequestIdApiIT` run found no header. Fixed by registering the production `RequestIdFilter` in `AbstractApiIT` (additive; every API test now runs through it).
- `StructuredLoggingIT` passed alone and failed in the full run: Boot initializes Logback once per JVM, so a context started earlier kept plain logs. The test now resets the logging system before its context and restores the default afterwards (including the `CONSOLE_LOG_STRUCTURED_FORMAT` system property, otherwise later tests also logged JSON).
- springdoc wrote a single example as `example` and kept invalid JSON as a string (Java text blocks turned `\"` into `"`); success responses had `*/*` and no schema. Fixed; `OpenApiSpecIT` now asserts parsed examples and the schema refs.
- The Problem schema first listed `type` and `instance`; real bodies never contain them. Removed, and `OpenApiSpecIT` now compares the schema with the keys of a real 409 body.
- The first draft of `curl-examples.md` claimed curl refuses a raw CR/LF in a header; checking showed it sends two headers instead. Text corrected.
- Endpoint count: the brief expected 5 (7 with T5.6); the code has 6 HTTP operations. The 5 matches the first five rows of `docs/plan.md` section 3, but one of them is `suggestedStartTimes` in the 409 body (a field, not an endpoint), so the agreed scope through Phase 4 is 4 endpoints: `POST /api/v1/appointments`, `GET /api/v1/appointments/{id}`, `POST /api/v1/appointments/{id}/cancel`, `GET /api/v1/dealerships/{id}/availability`. T5.6 adds the 2 of plan row 6: `GET /api/v1/dealerships`, `GET /api/v1/service-types`. 4 + 2 = 6; no endpoint outside the plan was added. Not counted as API endpoints: `/v3/api-docs` and `/swagger-ui` (springdoc, Phase 0), `/actuator/health|info|prometheus` (OQ-24), and the test-only `GET /test/fail` in `RequestIdApiIT` (test sources, not in the application).

**Not verified:**
- **Docker Compose verification is incomplete:** `docker compose run --rm test` and `docker compose up --build` were **not run successfully**; neither is claimed to pass. `docker compose build app` fails in this workspace (no network inside a build container: Maven download in `./mvnw dependency:go-offline` fails). What ran instead: `./mvnw verify` on the host JDK 21 with Testcontainers on the official `postgres:16-alpine`, and the packaged jar with profiles `demo,json` against the compose `postgres` service. So the compose `app` service (its `demo,json` setting, `docker compose logs app`) and the compose `test` service were not exercised.
- **T5.6 scope against issue #8:** not independently verified. GitHub API access to the repository is not enabled in this session, so the text of issue #8 was never read. T5.6 was implemented from the tech lead's Phase 5 brief (which lists T5.6 as NICE under issue #8, D5-9) and `docs/plan.md` (Phase 5 table, API table row 6). Confirmed against the brief and the plan only, not against the original issue.
- Also not verified: rendering on GitHub; the `deadlock` conflict path of the meter and log line (not forceable; same code path as the others); Swagger UI beyond the redirect and HTTP 200.

**What I changed/rejected:** (filled by the AI at the tech lead's request, from his decisions in the session)
- Rejected the name `booking.retry`: it counts conflicts that are not retried (vehicle, give-up). Renamed to `booking.conflict{resource}` (`booking_conflict_total`), tests and docs updated (D5-5).
- D5-4: kept the proposed classification, but required it to be documented that the metrics cover only calls entering `BookingService.book()`, and that each call records exactly one outcome (exact-delta tests).
- D5-7: asked whether the spec is only for repository tests or also for API consumers, and not to hard-code localhost if it could mislead them: it is for consumers; server `{baseUrl}`; deterministic output.
- D5-9: approved the ArchUnit changes only after a baseline run of the existing rules on unchanged code, with no rule weakened.
- Asked for MDC cleanup on every request and exception path, real ECS output (not only configuration), exact outcome and duration recording, confirmation that T5.6 is in issue #8's scope, and no test coverage cut for time.
- Review of the hand-over: required the endpoint count (6 vs the brief's 5/7) to be explained endpoint by endpoint, T5.6 to be marked as not verified against the original issue, and Docker Compose verification to stay marked incomplete, consistently in the hand-over and this log.
- Asked the AI to commit and push the branch (P-10 exception).

**Decisions made:** tech lead approved the checklist with changes: `booking.retry` renamed `booking.conflict{resource}` (D5-5); `rejected` scope and "exactly one outcome per `book()` call" (D5-4); the spec is for API consumers, no hard-coded localhost, deterministic (D5-7); ArchUnit changes only after a baseline run, no rule weakened (D5-9); no test cut for time.

## 2026-12-22: Phase 5 review round on PR #17: conflict count before the lookup, 503 for temporary DB failures
**Tool / model:** Claude (claude.ai), Claude Opus 5.5. Branch `feat/p5-observability` (PR #17), on top of `d7357ee`. Committed and pushed by the AI at the tech lead's request (P-10 exception).

**Delegated:** check the Codex review comment on `BookingService.replaceOrGiveUp` ("count clashes before the replacement lookup"), then fix it. The tech lead asked for one central place that decides which error is returned, not a `try/catch` at each call site.

**AI produced:**
- Checked the comment with a throwaway unit test before changing anything: technician clash, then the replacement lookup throws -> `onClash` called, `booking.conflict` 0 series, outcome `error` 1. The comment was right; scope: TECHNICIAN and BAY only (VEHICLE logs before its read; DEADLOCK has no lookup). Test removed.
- Explained why the existing global handler cannot fix it (at the handler the attempt and clash are gone, and `common` must not know `booking`), and that the error mapping is already central (`ErrorCode` + `ApiExceptionHandler`); the real gap was that every non-business exception became 500.
- D5-10: `BookingTelemetry.countConflict(clash)` is called once, right after the clash is classified, before any follow-up query; the action line is `logConflict`. No `try/catch` added.
- D5-11: new `ErrorCode.SERVICE_UNAVAILABLE` (category UNAVAILABLE, 503) and `ErrorCode.forUnexpected(Throwable)`, the one rule for non-business exceptions (temporary DB failures -> 503, else 500). `ApiExceptionHandler.handleUnexpected` uses it and adds `Retry-After: 5` (WARN instead of ERROR for 503). `BookingService.book` uses it for the outcome reason (`error/SERVICE_UNAVAILABLE`), so metric and HTTP status agree; the suggestions step moved into `bookWithSuggestions` so a failure there is classified too. `CancellationService` uses it for its failure line.
- Tests: `ErrorCodeTest` (classification includes UNAVAILABLE, changed on purpose; which exceptions map to 503 and which to 500), `ApiExceptionHandlerTest` (503 + Retry-After, cause not echoed; 500 has no Retry-After), `BookingServiceTest` (clash then lookup failure, technician and bay: conflict counted once; suggestions failing on a DB error -> `error/SERVICE_UNAVAILABLE`), `RequestIdApiIT` (503 over HTTP: header, code, requestId, Retry-After). `docs/api/openapi.yaml` regenerated (one line: the new code in the `Problem` enum).
- Docs: OQ-22 amendment, CLAUDE.md (D5-4 values, D5-10, D5-11, categories), f1 note, c4-3, curl-examples (503 not producible with cURL).

**AI's own verification:**
- `./mvnw verify` on the official `postgres:16-alpine`: surefire `Tests run: 220, Failures: 0`, failsafe `Tests run: 166, Failures: 0`, BUILD SUCCESS (before: 212 / 163).
- Mutation 5 (`countConflict` call removed): 2 `BookingServiceTest` and 4 `BookingMetricsIT` failures. Mutation 6 (`forUnexpected` always INTERNAL_ERROR): 2 `BookingServiceTest`, 2 `ApiExceptionHandlerTest`, 1 `ErrorCodeTest`, 3 `RequestIdApiIT` failures. Files restored and compared byte for byte.
- All Mermaid diagrams parse.

**Issues / surprises:**
- The workspace's Docker daemon had stopped between turns; the first verify run failed on "Could not find a valid Docker environment" (Testcontainers), not on the code. Restarted the daemon and re-ran.
- A conflict whose replacement lookup fails has no conflict log line (only the counter); the request's outcome line (`error`) and the handler's WARN/ERROR line carry the same requestId. Chosen over a wrapper object to keep the change small; the tech lead can ask for `ConflictRecord` instead.

**Not verified:** a real database outage against the running app (503 is tested with mocked and test-controller exceptions only); `docker compose run --rm test` and `docker compose up --build` (as before: the image cannot be built in this workspace); the `deadlock` conflict path.

**What I changed/rejected:** (filled by the AI at the tech lead's request, from his decisions in the session)
- Rejected a `try/catch` at the lookup site: errors must be handled in one class, and what each error returns must be decided up front.
- Approved: count the conflict at classification (D5-10) and the 503 `SERVICE_UNAVAILABLE` mapping in the one handler with a new error code (D5-11), in one commit on PR #17.

**Decisions made:** D5-10, D5-11 (tech lead, 2026-12-22).

## 2026-12-22: Phase 6 nice-to-haves: technician shifts (T6.1) and Idempotency-Key (T6.2) (issue #9)
**Tool / model:** Claude Code (CLI, Windows), Claude Opus 5.5. Branch `feat/p6-nice-to-have` from `origin/main` (`85075f4`). Not committed or pushed (P-10).

**Delegated:** Phase 6 brief (issue #9): checklist first, then T6.1 shifts (OQ-11), T6.2 Idempotency-Key (OQ-18), T6.3 create customer/vehicle (OQ-13), in that order; cut order T6.3, T6.2, T6.1, and tell the lead before cutting. The tech lead's review of the checklist gave "go" with two blocking items (V3 with a nullable `appointment_id` and the key row first in the attempt transaction, plus a forced race with a rollback while a second request waits; logging `org.hibernate.orm.jdbc.error=ERROR`) and adjustments (no refactor of `ExclusionViolationClassifier`, no shift query without candidates, `down -v` note).

**AI produced:**
- T6.1: V2 `technician_shift` (EXCLUDE no overlap, grid/order/day CHECKs), seed V101 (Alice Mon-Fri 08:00-13:00), `TechnicianShift` + repository projection, `SchedulingDataLoader.shifts`, `TechnicianShifts` (one predicate for F1.6, F1.8c, F4, F5), `SlotFinder.free(candidates, load, shifts)`.
- T6.2: V3 `idempotency_key`, `IdempotencyKey` (`Persistable`, so the key is persisted, not merged), `RequestHash`, `BookingResult`, `IdempotencyKeyConflict` (23505 on `idempotency_key_pk`, separate from the exclusion classifier), `BookingService.book(request, key)` (F1.2a lookup, key FIRST in the attempt, F1.8g replay/422), `IdempotencyKeyHeader` (format check, 400), `Idempotent-Replayed`, OpenAPI header and parameter docs, `IDEMPOTENCY_KEY_REUSED`, `booking.outcome{result=replayed}`, seam `afterIdempotencyKeyInsert`.
- Logging: `logging.level.org.hibernate.orm.jdbc.error=ERROR` with the reason, side effect and the PostgreSQL-log gap in `application.properties`.
- Tests: `TechnicianShiftsTest` (12), `ShiftApiIT` (11: refusal, listing, suggestions, T4.3 over 96 quarter hours, F1.8c with shifts, query counts), `IdempotencyApiIT` (12), `IdempotencyConcurrencyIT` (5, incl. the lead's rollback-while-waiting race), `SchemaConstraintsTest.Shifts`, `DemoSeedTest.demoShift`. Changed on purpose: `AvailabilityApiIT` (open minus closed day = 4 queries, was 3), `BookingMetricsIT.tagValuesAreBounded` (`replayed` allowed, and the test makes one replay itself), `ErrorCodeTest` (new code), `DemoSeedTest` (Flyway versions), `BookingServiceTest` (constructor), fixtures.
- Docs: data-model ERD + constraints, c4-3, f1 (F1.2a, key write, F1.8g, shift filter), f4/f5 (shift query and counts), `openapi.yaml` regenerated, `curl-examples.md` (shift refusal, EV listing, replay, 422, 400, replay after cancel; two existing 409 examples changed because of Alice's shift), CLAUDE.md state + D6-1..D6-6, D6-9, D5-4 change, OQ-11/OQ-18 status, plan section 7, `application-demo.properties` and `compose.yaml` reset note.

**AI's own verification:**
- `docker compose run --rm -v "<repo>/docs/api:/workspace/docs/api:ro" test` (`./mvnw verify`): surefire `Tests run: 242, Failures: 0`, failsafe `Tests run: 194, Failures: 0`, BUILD SUCCESS. The mount is needed because `.dockerignore` excludes `docs` (see Issues).
- Race classes 3 runs in a row in the test container (`BookingConcurrencyIT` 7, `IdempotencyConcurrencyIT` 5, `CancelConcurrencyIT` 1): 13/13 each run.
- Mutations (src mounted into the test container, each file restored and compared byte for byte): M1 shift filter removed from `SlotFinder` -> `ShiftApiIT.listedIffBookable` (T4.3 with shifts) and 3 more fail; M2 hash comparison removed -> `IdempotencyApiIT.sameKeyDifferentBody` 201 instead of 422 (+ the metrics test); M3 `idempotency_key_pk` removed from V3 -> all 5 `IdempotencyConcurrencyIT` tests fail (`sameKeySameBody` [201, 409], `sameKeyDifferentBodies` [201, 500]).
- Demo from `docker compose down -v` + `up`: Flyway applied 5 migrations; every cURL example run in order on the fresh seed, statuses as documented, responses pasted; a script compared every documented body with the run (volatile fields ignored). App log: no seed VIN, name or email; no Hibernate SQL error lines; replay line `Booking replayed appointmentId=4 idempotencyKey=demo-vios-oil-1`.
- All 8 Mermaid diagrams in `docs/architecture` parse with the `mermaid` npm package (a broken diagram is rejected by the same check).

**Issues / surprises:**
- Docker was off at the start; the first image build failed twice on network drops while Maven downloaded (`Premature end of Content-Length`, `SSL peer shut down`); a retry passed. No Dockerfile change.
- `OpenApiSpecIT.committedSpecIsCurrent` cannot pass in a plain `docker compose run --rm test`: `.dockerignore` excludes `docs`, so the file is missing in the image. Pre-existing since Phase 5 (Phase 5 ran on a host JDK). Proposed fix for the tech lead: mount `./docs/api:/workspace/docs/api:ro` in the compose `test` service.
- `OpenApiSpecIT.problemValuesMatchErrorCode` caught that `ApiProblem` lacked `IDEMPOTENCY_KEY_REUSED`; fixed.
- Deviation from the D6-4 text, for approval: the key format is checked in `IdempotencyKeyHeader` (controller), not with `@Pattern` on the header, because a constraint on a handler parameter switches Spring MVC to method validation and changes how the body's `@Valid` errors are reported. The 400 detail reads "Malformed request body: header Idempotency-Key ..." (the `INVALID_REQUEST` template says "body").
- Alice's demo shift changes the suggestions of two existing cURL 409 examples (11:45/12:00 no longer fit before 13:00); intended (S7), docs updated.

**Not verified:** T6.3 not started (cut pending the tech lead's answer), so mutation 4 (logging setting vs a real duplicate VIN) and the customer/vehicle demo were not run; plain `docker compose run --rm test` without the `docs/api` mount (fails `committedSpecIsCurrent`, see Issues); diagram rendering on GitHub; a shift edited between pre-check and insert (documented gap, D6-3); the documented F1.2a-to-pre-check window (OQ-20 fallback) is not forced by a test.

**What I changed/rejected:** (filled by the AI at the tech lead's request on 2026-12-22, from the decisions recorded in this entry, in `CLAUDE.md` and in the tech lead's review messages)
- Gave "go" on the checklist with two blocking items: (1) V3 with a nullable `appointment_id` and the key row as the first write of the attempt transaction, no `nextval` pre-reservation (D6-4), plus a forced race in which the first request rolls back while a second one waits on the key; (2) the logging setting `org.hibernate.orm.jdbc.error=ERROR` (withdrawn in the next entry).
- Adjustments: no refactor of `ExclusionViolationClassifier` (the key conflict stays a separate class); no shift query when a listing day or a suggestion walk has no candidate (D6-2); a `down -v` note for databases that already ran the demo seed.
- Approved D6-1..D6-6 and D6-9. The two deviations the AI reported (key-format check in the controller, compose mount for `docs/api`) were decided in the review round (next entry), not accepted silently.

**Decisions made:** D6-1..D6-6, D6-9, review items 1-6 (tech lead, 2026-12-22).

## 2026-12-22: Phase 6 review round: T6.3 cut, logging setting withdrawn, compose test mount, second key lookup
**Tool / model:** Claude Code (CLI, Windows), Claude Opus 5.5. Branch `feat/p6-nice-to-have`, same working tree as the entry above. After this round the whole Phase 6 tree was committed, pushed and opened as a PR against `main` by the AI at the tech lead's request (P-10 exception, under the lead's git identity).

**Delegated:** the tech lead's four decisions on the Phase 6 hand-over: (1) cut T6.3 and remove `logging.level.org.hibernate.orm.jdbc.error=ERROR` (no test without a duplicate-VIN path; both to future extensions; mutation 4 void); (2) keep the key-format check in the controller, document the "Malformed request body" detail; (3) mount `docs/api` read-only in the compose `test` service, no Dockerfile change, check the regenerate command in `OpenApiSpecIT`'s javadoc, run both commands, call Docker Compose verified only after a plain `docker compose run --rm test`; (4) close the F1.2a-to-pre-check window with a second key lookup before a 409, plus a `BookingServiceTest` case.

**AI produced:**
- (1) Setting removed (`application.properties` equals HEAD again); future extensions in `docs/assumptions.md` (create endpoints with the D6-7/D6-8 design, VIN-in-log fix, key TTL / stored body, absences, buffer); OQ-13 status, plan T6.x status, CLAUDE.md D6-7/D6-8 not built, D6-9 withdrawn.
- (2) D6-10: javadoc on `ErrorCode.REASON_INVALID_IDEMPOTENCY_KEY` and `IdempotencyKeyHeader`, note in `curl-examples.md`.
- (3) D6-11: `compose.yaml` `test` service mounts `./docs/api:/workspace/docs/api:ro`; c4-2 note. Finding: an extra `-v` on the same target (also with `:rw`) does not override the service's read-only mount, so the old regenerate command could no longer write; the javadoc command now copies the project to `/tmp/ws`, writes there and copies the file out through a second mount. It also replaces `-Dsurefire.skip=true`, which is not a surefire property (that run had executed all 242 unit tests), with `-Dtest=none -Dsurefire.failIfNoSpecifiedTests=false`.
- (4) D6-12: `BookingService.bookWithSuggestions` reads the key once more before a NOT_BOOKABLE leaves the service (F5.2a: same hash -> replay, different -> 422, none -> 409; before the suggestions are computed). `BookingServiceTest.KeyRecheck` (4 cases: second lookup replays, different hash 422, both empty 409, no key no lookup). Javadoc, f1 note, f5 diagram step, OQ-18 note.

**AI's own verification:**
- Regenerate command exactly as in the javadoc (Git Bash needs `MSYS_NO_PATHCONV=1`): only `OpenApiSpecIT` ran (8/8), BUILD SUCCESS, `openapi.yaml` rewritten with identical content (md5 unchanged).
- Plain `docker compose run --rm test` (no extra `-v`) on the final tree, image rebuilt: surefire `Tests run: 246, Failures: 0`, failsafe `Tests run: 194, Failures: 0`, BUILD SUCCESS. Docker Compose test verification: done.
- Race classes 3 runs in a row on the final image: 13/13 each run.
- Mutation 5 (second lookup removed): `secondLookupReplays` gets the 409 `VEHICLE_ALREADY_BOOKED`, `secondLookupDifferentHash` and `stillNoKeyRefuses` fail too; file restored byte for byte.
- Demo on the final tree: `docker compose down -v`, `docker compose up --build`, 5 migrations, every cURL example run in order; all documented responses equal the run (volatile fields ignored); app log has no seed VIN, name or email. Database reset again afterwards.
- All 8 Mermaid diagrams parse.

**Issues / surprises:** the read-only service mount cannot be overridden per run (above). `application.properties` showed as modified after the revert only because of line endings; content checked equal to HEAD (md5 without CR), then checked out from HEAD.

**Not verified:** diagram rendering on GitHub; a shift edited between pre-check and insert (documented gap, D6-3); the regenerate command on Linux/macOS shells (run on Windows Git Bash only).

**What I changed/rejected:** (filled by the AI at the tech lead's request on 2026-12-22, from the decisions recorded in this entry, in `CLAUDE.md` and in the tech lead's review messages)
- Cut T6.3 (create customer and vehicle) for time, and withdrew the logging setting: nothing could produce a duplicate VIN, so it had no test. Both moved to future extensions; mutation 4 void.
- Approved the key-format check in the controller with a fixed reason constant (D6-10), and kept the "Malformed request body" detail documented instead of changing the template.
- Approved the read-only `docs/api` mount instead of a Dockerfile change (D6-11), and required a plain `docker compose run --rm test` to be green before Docker Compose counted as verified.
- Did not leave the F1.2a-to-pre-check window as a documented gap: required the second key lookup before a 409 with a unit test (D6-12).
- Asked the AI to commit, push and open PR #18 under my git identity, without AI attribution (P-10 exception).

**Decisions made:** T6.3 cut, D6-9 withdrawn, D6-10, D6-11, D6-12 (tech lead, 2026-12-22).

## 2026-12-22: Submission check and presentation kit (after PR #18)
**Tool / model:** Claude Code (CLI, Windows), Claude Opus 5.5.

**Delegated:** after the Phase 6 commit and PR #18 (previous entry): run the project, check it against the recruiter's email and the brief's deliverables, and help prepare the video and the talking points on the solution and the design.

**AI produced:**
- A gap list: code, tests, OpenAPI, cURL examples and the public repository were done; the System Design Document, the README (with the AI Collaboration Narrative) and the video were missing; PR #18 not merged.
- A private claude.ai page "Keyloop submission kit" (outside the repository): deliverables checklist, a 9-minute video script (what to show and what to say for each part, AI story 1:30), 8 rehearsed demo steps, design talking points, a technology table, likely interview questions and two email drafts (confirm the process now; submit later). Personal facts (name, years of experience, stack) left as blanks for the tech lead.

**AI's own verification:**
- Ran the demo sequence of the script on a fresh demo database: EV listing 08:00-11:30 (15 starts); book vehicle 2 EV 10:00 -> 201; vehicle 3 same slot -> 409 `NO_QUALIFIED_TECHNICIAN_AVAILABLE`, suggestions Tue 11:30, Wed 08:00, Wed 08:15; vehicle 3 at 13:00 -> 409, suggestions Wed 08:00, 08:15, 08:30; listing afterwards 08:00, 08:15, 08:30, 11:30; same Idempotency-Key twice -> 201 then 201 `Idempotent-Replayed: true`; cancel twice -> 200 then 409; metrics confirmed 2, not_bookable 2, replayed 1. The database was reset with `docker compose down -v` after each rehearsal.
- Checked the script's claims against the repository before publishing; two were wrong and were replaced: "DST days have 92 or 100 slots" (the tests assert something else: the skipped hour is not listed and the repeated hour is listed twice) and "row locks prevent deadlocks" (they make racers queue; a deadlock is still retried).

**Issues / surprises:** the first rehearsal's response parser failed on the two 409 bodies (a bug in the rehearsal script, not in the app); re-run on a fresh database.

**What I changed/rejected:** (filled by the AI at the tech lead's request on 2026-12-22, from the decisions recorded in this entry, in `CLAUDE.md` and in the tech lead's review messages)
- Asked for the project to be checked against the recruiter's email and the brief before anything new was written; took the gap list (design document, README with the narrative, video) as the scope of Phase 7.
- Personal facts in the video script and the emails stay mine to fill (left blank by the AI).

**Decisions made:** none.

---

## 2026-12-22: Phase 7 documentation, manual testing, clean-clone check (issue #10)
**Tool / model:** Claude Code (CLI, Windows), Claude Opus 5.5. Branch `docs/p7-submission` (name from issue #10), created locally from `feat/p6-nice-to-have` (`9028fba`) while PR #18 was open; after PR #18 was merged it was fast-forwarded to `main` (`c2e46e3`, same tree). Committed, pushed and opened as a PR against `main` by the AI at the tech lead's request (P-10 exception, under the lead's git identity).

**Delegated:** start Phase 7 (T7.1-T7.4) and help with the AI Collaboration Narrative. During the session: move the manual testing to Postman or Swagger, keep Swagger running with demo data, and explain how to test.

**AI produced:**
- `docs/system-design.md` (T7.1): summary, scope, architecture diagram (Mermaid flowchart) and component roles, data model and the constraints that carry the design, data flow (simplified F1 sequence and the other flows), the concurrency argument with its evidence, technology choices, observability (tracing described, not built, as decided in OQ-24), assumed scale and failure handling, assumptions table (15 rows with OQ/G ids), trade-offs, future extensions, and "How GenAI was used in the design phase" written from this log.
- `README.md` (T7.2): run, try, test, build, API at a glance, how it works, layout, test overview, assumptions, documentation map, and the **AI Collaboration Narrative, drafted by the AI from this log at the tech lead's request** (plan T7.2 said "written by the tech lead"). It ends with a line saying so; the tech lead reviews and edits it.
- `docs/manual-testing.md` and `docs/postman/keyloop-service-scheduler.postman_collection.json` (new, at the tech lead's request): a 17-step Swagger UI walkthrough with the bodies to paste; a Postman collection of 40 requests in 13 folders with 110 assertions. The collection computes the next Tuesday (or takes `dayOverride`), captures ids from responses, uses a new Idempotency-Key per run, and cancels what it booked in a cleanup folder, so it can be run again without resetting the database. The generator script stays outside the repository; the JSON is the artefact.
- `docs/requirements.md` section 3 ticked with links (narrative and video left open), section 4 status line; Phase 7 state in `CLAUDE.md` and `docs/plan.md`; this entry and the one above.
- Second request of the session, Swagger prefill (D7-1): `booking/web/TryItOutExamples`, a springdoc `OpenApiCustomizer` that gives Swagger UI's "Try it out" a bookable body (vehicle 1, oil change, London, the next Tuesday at 09:00 London time, from the injected `Clock`) and examples for the availability parameters (dealership 1, service type 1, that day) and the appointment ids (1); no example for `Idempotency-Key` or `vehicleId`, which Swagger would send on every Execute. No controller changed. `TryItOutExamplesTest` (6). `docs/api/openapi.yaml` regenerated (examples only; the test clock gives 2027-01-05). c4-3, `manual-testing.md`, `CLAUDE.md` (D7-1).
- The open "What I changed/rejected" sections of seven entries, filled at the tech lead's request from the recorded decisions.

**AI's own verification:**
- T7.4, clean clone from GitHub (`feat/p6-nice-to-have` at `9028fba`, into `target/p7-clean-clone`): `docker compose run --rm --build test`: surefire `Tests run: 246, Failures: 0, Errors: 0, Skipped: 0`, failsafe `Tests run: 194, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS. `docker compose up --build -d` from the clone: health UP; Postman (Newman) 40 requests, 110 assertions, 0 failed; the README quick start booked with 201. Then the clone was stopped with `down -v` and the main app restarted on a fresh database.
- README "Try it" block extracted from the file and run as written on a fresh database: 201, `Location: .../appointments/1`, GET 200.
- Swagger walkthrough: the 17 steps sent as the same HTTP requests, in order, on a fresh database; every status, code, reason, suggestion and id equals the guide (for example step 7: 409 `NO_QUALIFIED_TECHNICIAN_AVAILABLE`, suggestions 12-29 11:30, 12-30 08:00, 12-30 08:15; step 12: 201 `Idempotent-Replayed: true`, same `Location`).
- Postman via Newman (`postman/newman:6-alpine`): fresh database 40/40 requests, 110/110 assertions; run again twice without a reset: 110/110 each time.
- Facts in the design document and the narrative checked against this log, the code and the tests; corrected before the hand-over: the pile-up numbers (23 deadlocks and 23.6 s without row locks, about 0.65 s with them), the listing cost (exactly 4 more statements for an open day than a closed one, shifts included), the OQ-17 review point, the number of implementation choices changed (7 of 10), the lowest-id example, and claims the log does not support (a "not verified" list in every PR; a checklist before every phase).
- 75 relative links and anchors in the four changed documents resolve; the two new Mermaid diagrams parse (same parser as Phase 6).
- D7-1: the first version called `clock.withZone(...)`, which the test clock refuses on purpose ("the application reads instants only"), so `OpenApiSpecIT` failed 8/8 in the regenerate run; changed to `LocalDate.ofInstant(clock.instant(), ...)`. Then: regenerate command from the `OpenApiSpecIT` javadoc 8/8, BUILD SUCCESS; `TryItOutExamplesTest` 6/6, `ArchitectureTest` 5/5, `OpenApiSpecIT` 8/8 against the regenerated file. Full `docker compose run --rm test` with D7-1: surefire `Tests run: 252, Failures: 0, Errors: 0, Skipped: 0` (246 + 6 new), failsafe `Tests run: 194, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS; README and requirements counts updated to 446. App rebuilt (`down -v`, `up --build`): `/v3/api-docs` carries the body example `2026-12-29T09:00:00Z` and the availability date `2026-12-29`; posting that example returns 201, the prefilled listing 200; database reset afterwards.

**Issues / surprises:**
- The first Newman run failed 1 of 110 assertions: the health body also holds `groups` (liveness, readiness), so my assertion `{status: 'UP'}` was wrong. Changed to "status UP, no `components`"; the app was right.
- `HELP.md` (Spring Initializr leftover) says "No Docker Compose services found. As of now, the application won't start!". The AI recommended deleting it because a reviewer would see it; that was wrong: `.gitignore` (line 1) ignores it, it was never committed, and the clean clone from GitHub does not have it. At the tech lead's request only the local copy was deleted.
- Swagger UI prefilled the booking body from the schema (ids 0, the current time), which the API refuses. First answer: the guide gives the bodies to paste. The tech lead then asked for a prefilled body: done with D7-1 (above), as a customizer, so no Phase 2-5 controller changed.
- ai-log pass (T7.3): "What I changed/rejected" was open in five entries (Phase 3 review fixes, Phase 4 review round, Phase 4 Lombok constructors, both Phase 6 entries) and in the two entries of this session; filled at the tech lead's request. Still for the tech lead: the first entry (2026-12-20) lists P-1, P-2, P-5 and P-6 under "What I changed/rejected", which were decided on 2026-12-21 in the third entry; the Phase 3 review-fixes entry names the model "Claude Opus 5.6". Not changed: these are the tech lead's text.

**Not verified:** rendering of the new Mermaid diagrams on GitHub; the host-JDK commands in the README (`./mvnw verify`, `./mvnw -B package`; the host JDK is 17, P-7 makes Docker the supported path); importing the collection into the Postman desktop app (Newman uses the same runtime); the README date one-liner on macOS (BSD `date`).

**What I changed/rejected:** (filled by the AI at the tech lead's request on 2026-12-22, from the decisions recorded in this entry, in `CLAUDE.md` and in the tech lead's review messages)
- Started Phase 7 before PR #18 was merged; the branch is stacked on Phase 6.
- Asked the AI to draft the AI Collaboration Narrative from this log, although the plan said I write it; the draft says so in its last line, and I review and edit it before submission.
- Asked for manual testing in Postman or Swagger UI, with Swagger running on the demo data, and for Swagger to prefill the booking body. The AI computes the example from the clock (D7-1) instead of a fixed date, which would go stale; this choice is for my review.
- Asked the AI to fill the open "What I changed/rejected" sections from the recorded decisions (this pass).

**Decisions made:** D7-1 (Swagger "Try it out" examples from the clock), at the tech lead's request; the clock-based form is the AI's choice, for review. The tech lead asked the AI to draft the AI Collaboration Narrative (T7.2 wording) and to add the Postman collection and the Swagger guide.

## 2026-12-22: Demo check: Swagger prefilled the Idempotency-Key (after PR #19)
**Tool / model:** Claude Code (CLI, Windows), Claude Opus 5.5.

**Delegated:** check that the database and the running app are ready for the demo and the video.

**AI found:**
- The demo database was not fresh: appointment 1 (CANCELLED) and one stored Idempotency-Key, `golf-2027-01-05-0900`. The app log showed the tech lead's Swagger session: booking confirmed (appointment 1), the same request replayed, then cancelled.
- That key is the example on the header's `@Schema` in `AppointmentController` (Phase 6). Swagger UI fills a parameter from its schema's example, so "Try it out" sent the key on every Execute. D7-1 had cleared only the parameter's own example. Sent as Swagger sends them, bodies B, C, H and I of the walkthrough all returned 422 `IDEMPOTENCY_KEY_REUSED` instead of 201, 409, 422 `START_TIME_IN_PAST` and 400 `START_TIME_NOT_ON_GRID`: from step 6 on, the demo would have failed unless the field was cleared by hand.

**AI produced:**
- `booking/web/TryItOutExamples`: also removes the example of the `Idempotency-Key` schema (and its "example set" flag, so swagger-core does not write `example: null`); javadoc says why. The Phase 6 controller annotation is unchanged.
- `TryItOutExamplesTest.customise`: the header in the test now carries a schema example, as in the controller, and the test asserts that it is gone.
- `docs/api/openapi.yaml` regenerated: one line less (`example: golf-2027-01-05-0900` under the header schema); the pattern and the description stay.
- `CLAUDE.md` (D7-1) and this entry. Committed and pushed by the AI at the tech lead's request (P-10 exception, under the tech lead's git identity). The request was "push to PR #19", but #19 had been merged a few minutes before, so the commit went to `main` in a new PR, #20.

**AI's own verification:**
- Regenerate command from the `OpenApiSpecIT` javadoc: exit 0; the diff of `openapi.yaml` is that one line.
- `docker compose run --rm test ./mvnw -B verify -Dit.test=OpenApiSpecIT`: surefire `Tests run: 252, Failures: 0, Errors: 0, Skipped: 0`, failsafe `Tests run: 8, Failures: 0, Errors: 0, Skipped: 0` (`OpenApiSpecIT`), BUILD SUCCESS.
- App rebuilt on a fresh database (`down -v`, `up -d --build`): `/v3/api-docs` has the header schema `{type: string, pattern: [A-Za-z0-9-]{1,64}}` with no example; the body example is `2026-12-29T09:00:00Z`.
- The 17 walkthrough steps sent as Swagger now sends them (no `Idempotency-Key` except steps 11-13): every result as in `docs/manual-testing.md`, plus the Ho Chi Minh booking (201, 08:00-10:30). Then `down -v` and `up -d` again: migrations 1, 2, 3, 100, 101 succeeded; dealerships 2, opening hours 17, service types 4, technicians 5, shifts 5, bays 8, customers 4, vehicles 5, appointments 0, keys 0; health 200, Swagger UI 200.

**Issues / surprises:**
- The earlier D7-1 check missed this: it looked at the parameter's `example`, not at its schema's, and the earlier 17-step check sent the requests by curl without a header, so it could not see what Swagger UI sends.
- My first script for the 17 steps crashed after step 6 on its own parser (`reasons` is a list of strings); steps 7-17 were then sent without repeating 1-6.

**Not verified:** Swagger UI in a browser (still only the spec and the same HTTP requests); the full `docker compose run --rm test` was not re-run after this change (unit tests and `OpenApiSpecIT` were; no other test reads the spec).

**What I changed/rejected:** _to be filled by the tech lead_

**Decisions made:** none new; the D7-1 code now does what D7-1 says ("no example for `Idempotency-Key`").
