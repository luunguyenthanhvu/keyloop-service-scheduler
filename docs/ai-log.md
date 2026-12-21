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

**What I changed/rejected:** _(tech lead to fill after reviewing the plan)_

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

**What I changed/rejected:** _(tech lead to fill)_ e.g. P-1 kept Lombok instead of records; P-2 JPQL instead of native SQL; P-5 rejected; P-6 `json` profile; new rule that the AI never commits.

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
