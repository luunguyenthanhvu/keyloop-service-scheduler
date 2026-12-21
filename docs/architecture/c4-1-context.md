# C4 level 1: System context

Shows only what the approved plan contains. Update it in the same PR as any change to who talks to the system.

```mermaid
C4Context
    title System context: Unified Service Scheduler (backend only)

    Person(user, "Service advisor / customer", "Requests a service appointment for a vehicle at a dealership and time")
    System_Ext(client, "Client mock", "No real UI (REQ-4.3): OpenAPI spec (Swagger UI) and cURL examples")
    System(scheduler, "Unified Service Scheduler", "REST API: checks that a qualified technician and a compatible bay are free for the whole duration, then confirms and stores the appointment")
    System_Ext(monitoring, "Monitoring (operator)", "Scrapes metrics and probes health. Not part of this repo")

    Rel(user, client, "Uses")
    Rel(client, scheduler, "Books, reads and cancels appointments", "HTTPS/JSON")
    Rel(monitoring, scheduler, "Reads health and metrics", "HTTP, Actuator")

    UpdateLayoutConfig($c4ShapeInRow="2", $c4BoundaryInRow="1")
```

Notes:
- No authentication (OQ-14). The system does not call any other system: dealerships, technicians, bays, customers and vehicles live in its own database (OQ-13, OQ-15).
- Monitoring is drawn as an external consumer of the Actuator endpoints (OQ-24). Which tool scrapes them is not decided and not built.
- Mermaid's C4 support is marked experimental. If it does not render on GitHub, replace it with a `flowchart` holding the same boxes and record why here.
