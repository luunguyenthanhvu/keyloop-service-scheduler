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

**What I changed/rejected:** _(tech lead to fill)_

**Decisions made:** none

---

## 2026-12-21: Implementation on branch `feat/booking-core` (Claude on claude.ai)
**Tool / model:** Claude on claude.ai (Opus 5.5), cloud workspace with Java 21 and a local PostgreSQL 16. No Docker in that workspace.

**Delegated:** Implement the agreed decisions (OQ-1 to OQ-26, decided in the terminal session and reviewed in this chat): schema, booking flow, API, observability, tests, design doc, README, cURL examples, OpenAPI export. Work on a feature branch; the tech lead reviews, runs `./mvnw verify` locally and merges.

**AI produced:**
- `V1__schema.sql` (3 exclusion constraints, grid CHECK, VIN CHECK), `db/seed/V100__demo_data.sql`.
- Booking core: `BookingService` (per-attempt transactions, retry on 23P01 replacing only the clashing resource, max 3), `BookingRules`, `AvailabilityChecker`, `ExclusionViolations`, `CandidateOrdering`.
- API: book, get, cancel, availability, reference data; RFC 9457 errors with `code`, `reasons`, `conflictingAppointmentId`.
- Observability: `RequestIdFilter`, `BookingMetrics`, ECS JSON logs, actuator.
- 54 tests; `docs/system-design.md`, `docs/curl-examples.md`, `docs/api/openapi.yaml`, `README.md`, `compose.yaml`, `Dockerfile`.

**AI's own verification (evidence):**
- Schema applied to PostgreSQL 16 by hand before any Java: back-to-back insert accepted; overlapping technician and vehicle inserts rejected with SQLSTATE 23P01 and the expected constraint names; a CANCELLED overlap accepted; a VIN containing "O" rejected; `EXPLAIN` shows the availability query using the exclusion constraint's GiST index.
- `./mvnw test` with `TEST_DB_URL` pointing at the local PostgreSQL: 54 tests, 0 failures. The concurrency suite was then run 5 more times: green each time.
- Mutation check: with the technician and bay exclusion constraints deleted, the race tests fail (3 of 4; the vehicle one is unaffected, as expected).
- Ran the packaged jar against the seeded database and executed every cURL example; exported `/v3/api-docs.yaml`; Swagger UI returns 200.

**Issues / surprises:**
- Maven Central was blocked in the AI's workspace until the tech lead allowed `repo.maven.apache.org`.
- **The first natural race test was too weak:** it passed even with the exclusion constraints deleted, because the 20 threads did not actually overlap between check and insert. Fixed with a 100 ms simulated delay and an assertion that at least one loser was stopped by the database.
- A 400 for an unknown field leaked the Java class name of the request; the message is now sanitised.
- **Not verified by the AI** (no Docker in its workspace): the Testcontainers path of the tests, `compose.yaml`, and the `Dockerfile`. These must be run locally.
- OQ-3 values (Monday to Friday, 08:00 to 18:00) were chosen by the AI as the concrete "shared window"; confirm or change in `OpeningHours`.
- Removed Lombok and devtools from the scaffold; DTOs are records.

**What I changed/rejected:** _(tech lead to fill after review)_

**Decisions made:** none new; implements OQ-1 to OQ-26.
