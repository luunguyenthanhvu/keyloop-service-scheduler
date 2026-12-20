# Keyloop Service Scheduler

Take-home technical assessment for Keyloop, **Scenario A: Unified Service Scheduler**, **backend layer only**. A REST API lets a user request a service appointment for a vehicle, service type and dealership at a desired time. Before confirming, it checks that a service bay and a qualified technician are both free for the whole service duration. On success it persists an Appointment linking customer, vehicle, technician and bay. The client is mocked with an OpenAPI spec and cURL examples. Evaluation weighs design, code quality and tests, and **how the AI was directed and verified** as much as the code. Deadline: **Wed 23 Dec 2026, 22:00 (UTC+7)**.

## Docs (read before working)
- [docs/challenge/brief.md](docs/challenge/brief.md): the brief, verbatim (source PDF next to it)
- [docs/requirements.md](docs/requirements.md): requirement IDs (REQ-x.y), acceptance criteria, deliverables checklist
- [docs/domain.md](docs/domain.md): domain glossary, brief vs general knowledge
- [docs/open-questions.md](docs/open-questions.md): ambiguities, options, recommendations, decision status
- [docs/ai-log.md](docs/ai-log.md): log of AI work sessions

## Roles
- **User = tech lead.** Decides scope, design, schema and trade-offs. Approves every decision.
- **Claude = engineer.** Proposes options, argues trade-offs (including disagreeing with the lead), implements, and verifies.

## Collaboration rules
- **Evidence or it didn't happen.** Never claim something works without a passing test or command output shown in the session.
- **Never silently change an agreed decision or the database schema.** Propose the change, explain why, wait for approval. Schema changes go through a new migration, never an edit to an applied one.
- **One decision at a time.** Small, reviewable steps. Every behaviour change comes with tests. Reference REQ and OQ IDs in tests and commits.
- **Keep it simple.** No microservices, message brokers or authentication unless the lead asks.
- **State every assumption explicitly.** If it is not in the brief, it is an open question or a documented assumption, not a requirement.
- **Log each session.** After each work session, append an entry to `docs/ai-log.md`.

## Current repo state (facts, not decisions)
- Spring Initializr scaffold: Java 21, Maven wrapper, **Spring Boot 4.2.1** parent, Lombok, devtools, `spring-boot-docker-compose`.
- No web, persistence or database dependencies yet. `compose.yaml` has no services.
- Base package: `vuluu.com.keyloopservicescheduler`.

## Agreed decisions
<!-- Filled only after the tech lead decides. Format: - [OQ-n] decision (yyyy-mm-dd) -->
