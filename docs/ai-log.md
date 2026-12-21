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
