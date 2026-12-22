# F3 Cancel

Phase 4 (issue #7), T4.1, OQ-19, D4-1, D4-2. Test: `F3FlowIT` walks the success path and names each step in its assertions; refusal paths and the "slot bookable again" check are in `CancelApiIT`; two parallel cancels are in `CancelConcurrencyIT`. Update this diagram in the same PR as any change to the flow (rule b).

```mermaid
sequenceDiagram
    autonumber
    actor C as Client
    participant W as booking/web<br/>AppointmentController
    participant S as booking/service<br/>CancellationService
    participant DB as PostgreSQL

    C->>W: F3.1 POST /api/v1/appointments/{id}/cancel (no body)
    W->>W: F3.2 Parse id — 400 INVALID_REQUEST
    W->>S: cancel(id)
    Note over S,DB: one READ COMMITTED transaction
    S->>DB: F3.3 SELECT appointment ... FOR UPDATE (PESSIMISTIC_WRITE, D4-1) — 404 NOT_FOUND
    Note over S,DB: a second concurrent cancel waits here until the first commits
    S->>S: F3.4 status CANCELLED — 409 APPOINTMENT_ALREADY_CANCELLED (checked first: CANCELLED is final)
    S->>S: F3.5 now >= startAt (injected Clock) — 422 APPOINTMENT_ALREADY_STARTED
    S->>DB: F3.6 UPDATE status = CANCELLED, cancelled_at = now (CHECK appointment_cancelled_at_matches_status)
    Note over DB: partial exclusion constraints (WHERE status = 'CONFIRMED') stop counting the row: the slot is free
    S-->>W: AppointmentResponse (mapped in booking/service)
    W-->>C: F3.7 200 {status: CANCELLED, cancelledAt} (D4-2)
    C->>W: F3.8 GET /api/v1/appointments/{id}
    W-->>C: 200 same body, the start can be booked again through F1
```

Notes:
- No rescheduling (OQ-19). No other write: freeing the technician, bay and vehicle is the constraints' `WHERE status = 'CONFIRMED'`.
- `BookingAttemptListener.afterCancelLock` (P-3 test seam, no-op in production) runs between F3.3 and F3.4; tests delay there to make two cancels overlap. Not drawn.
- The 409/422 arrows are rendered by `common/error/ApiExceptionHandler` (RFC 9457 + `code`), with no `reasons` and no `suggestedStartTimes`.
