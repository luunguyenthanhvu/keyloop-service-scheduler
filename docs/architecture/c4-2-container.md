# C4 level 2: Containers

Shows only what the approved plan contains. Update it in the same PR as any change to containers, their technology or how they talk to each other.

```mermaid
C4Container
    title Containers: Unified Service Scheduler

    System_Ext(client, "Client mock", "OpenAPI spec + cURL examples (REQ-4.3)")
    System_Ext(monitoring, "Monitoring (operator)", "Prometheus-compatible scraper, not part of this repo")

    System_Boundary(scheduler, "Unified Service Scheduler") {
        Container(api, "Scheduler API", "Java 21, Spring Boot 4.2 (Web MVC, Data JPA, Flyway); Docker image, compose service app, profiles demo,json (ECS JSON logs)", "REST endpoints under /api/v1; booking rules; availability check; retry on lost races (OQ-8, OQ-17)")
        Container(actuator, "Actuator endpoints", "Spring Boot Actuator, Micrometer", "Same process as the API: /actuator/health (UP/DOWN, no details), /info (build info), /prometheus (booking_outcome, booking_duration, booking_conflict) (OQ-24, D5-6)")
        ContainerDb(db, "PostgreSQL 16", "postgres:16-alpine, compose service postgres, volume postgres-data", "Schema by Flyway (db/migration); demo data only with the demo profile (db/seed). Exclusion constraints are the final guard against double booking (REQ-2.8)")
    }

    Rel(client, api, "POST/GET /api/v1/appointments, /cancel; GET availability, /dealerships, /service-types; GET /v3/api-docs", "HTTPS/JSON")
    Rel(api, db, "Reads and writes; one READ COMMITTED transaction per booking attempt", "JDBC")
    Rel(monitoring, actuator, "Scrapes", "HTTP")

    UpdateLayoutConfig($c4ShapeInRow="3", $c4BoundaryInRow="1")
```

Notes:
- "Scheduler API" and "Actuator endpoints" run in **one** JVM process (one deployable). They are drawn apart only because they have different consumers.
- Packages inside the API (P-8 revised 2026-12-21: `booking/web`, `booking/service`, `domain`, `common/config`, `common/error`, `common/observability`) are drawn in the level-3 diagram [c4-3-component.md](c4-3-component.md).
- Packaging (P-7, revised): `Dockerfile` stages `build` -> `runtime` produce the `app` image (JRE 21, non-root). `docker compose up --build` starts `postgres` and `app`; `docker compose down -v` removes the data volume. The `test` stage/service runs `./mvnw verify` and is a build-time tool, not a runtime container, so it is not drawn. It mounts `docs/api` read-only (Phase 6, D6-11), because the image holds only the build inputs and `OpenApiSpecIT` compares the committed spec with the code.
- Mermaid's C4 support is marked experimental. If it does not render on GitHub, replace it with a `flowchart` holding the same boxes and record why here.
