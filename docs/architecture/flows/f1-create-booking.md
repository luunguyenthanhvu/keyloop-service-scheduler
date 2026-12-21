# F1 Create booking

Phase 2 (issue #5). Test: `F1FlowIT` walks the success path and names each step in its assertions; refusal paths are in `AppointmentApiIT`. Update this diagram in the same PR as any change to the flow (rule b).

```mermaid
sequenceDiagram
    autonumber
    actor C as Client
    participant W as booking/web<br/>AppointmentController
    participant S as booking/service<br/>BookingService
    participant R as BookingRules (Clock)
    participant A as AvailabilityChecker
    participant DB as PostgreSQL

    C->>W: F1.1 POST /api/v1/appointments {vehicleId, serviceTypeId, dealershipId, startTime+offset}
    W->>W: F1.2 Validate body (jakarta.validation, unknown fields) — 400 INVALID_REQUEST
    W->>S: book(request)
    Note over S,DB: read-only transaction
    S->>DB: F1.3 Load dealership, service type, vehicle — 404 NOT_FOUND
    S->>DB: F1.4 Duration: dealership override else default; end = start + duration (OQ-4)
    S->>R: F1.5 Grid (400) → past / 90 days (422) → one opening interval, local time (422)
    S->>A: F1.6 Pre-check, JPQL overlap start < :end AND end > :start
    A->>DB: free qualified technicians, free bays of the required type, vehicle overlaps
    A-->>S: AvailabilityResult
    S-->>C: 409 NOT_BOOKABLE + all reasons[] (+ conflictingAppointmentId) — nothing written
    S->>S: F1.7 Lowest technician id, lowest bay id (CandidateOrdering, OQ-8)
    Note over S,DB: own READ COMMITTED transaction
    S->>DB: F1.8 INSERT appointment (customer = vehicle owner snapshot), saveAndFlush
    Note over DB: Exclusion constraints are the final guard (REQ-2.8). Phase 3 (F2) maps 23P01 and retries; in Phase 2 a lost race is 500.
    S-->>W: AppointmentResponse (mapped in booking/service)
    W-->>C: F1.9 201 Created + Location /api/v1/appointments/{id}
    C->>W: F1.10 GET /api/v1/appointments/{id}
    W-->>C: 200 same body (404 NOT_FOUND if unknown)
```

Notes:
- `autonumber` gives Mermaid's own arrow numbers; the `F1.x` labels are the step ids used in tests and reviews.
- The 409 arrow is drawn from the service for readability; the error body is rendered by `common/error/ApiExceptionHandler` (RFC 9457 + `code`).
