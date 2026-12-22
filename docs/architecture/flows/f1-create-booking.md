# F1 Create booking

Phase 2 (issue #5), retry branch Phase 3 (issue #6), suggestions on 409 Phase 4 (issue #7, see [f5-suggested-start-times.md](f5-suggested-start-times.md)), technician shifts and Idempotency-Key Phase 6 (issue #9: F1.2a, F1.6 shift filter, F1.8 key write, F1.8g, and the second key lookup F5.2a before a 409; tests `ShiftApiIT`, `IdempotencyApiIT`, `IdempotencyConcurrencyIT`). **F2 "Lost race and retry" is drawn inside this flow as F1.8a-F1.8f, and `BookingConcurrencyIT` is its flow test** (plan rule 9 amendment, 2026-12-22). Test: `F1FlowIT` walks the success path and names each step in its assertions; refusal paths are in `AppointmentApiIT`; the retry steps F1.8a-F1.8f are asserted by name in `BookingConcurrencyIT` (forced races) and `BookingServiceTest`. Update this diagram in the same PR as any change to the flow (rule b).

```mermaid
sequenceDiagram
    autonumber
    actor C as Client
    participant W as booking/web<br/>AppointmentController
    participant S as booking/service<br/>BookingService
    participant R as BookingRules (Clock)
    participant A as AvailabilityChecker
    participant DB as PostgreSQL

    C->>W: F1.1 POST /api/v1/appointments {vehicleId, serviceTypeId, dealershipId, startTime+offset} [Idempotency-Key]
    W->>W: F1.2 Validate body (jakarta.validation, unknown fields) and the Idempotency-Key format — 400 INVALID_REQUEST
    W->>S: book(request, key)
    opt F1.2a Idempotency-Key present (T6.2, OQ-18)
        S->>DB: read idempotency_key by key (fresh read-only tx)
        S-->>C: committed, same request hash: 201 + same Location + Idempotent-Replayed: true (appointment as it is now)
        S-->>C: committed, different hash: 422 IDEMPOTENCY_KEY_REUSED
    end
    Note over S,DB: read-only transaction
    S->>DB: F1.3 Load dealership, service type, vehicle — 404 NOT_FOUND
    S->>DB: F1.4 Duration: dealership override else default, end = start + duration (OQ-4)
    S->>R: F1.5 Grid (400) → past / 90 days (422) → one opening interval, local time (422)
    S->>A: F1.6 Pre-check, JPQL overlap start < :end AND end > :start
    A->>DB: free qualified technicians, free bays of the required type, vehicle overlaps
    A-->>S: AvailabilityResult
    S->>DB: F1.6 technician shifts of the dealership (one query), keep only technicians on shift (T6.1, OQ-11)
    S-->>C: 409 NOT_BOOKABLE + all reasons[] (+ conflictingAppointmentId) + suggestedStartTimes (F5) — nothing written
    S->>S: F1.7 Lowest technician id, lowest bay id (CandidateOrdering, OQ-8)
    loop attempt 1..10 (OQ-17, D3-4)
        Note over S,DB: own READ COMMITTED transaction per attempt
        S->>DB: F1.8 [with a key: INSERT idempotency_key, appointment_id NULL, FIRST] Lock vehicle, technician, bay rows in that order (FOR NO KEY UPDATE, D3-3), then INSERT appointment (customer = vehicle owner snapshot), saveAndFlush [with a key: UPDATE idempotency_key SET appointment_id]
        Note over DB: Exclusion constraints are the final guard (REQ-2.8), the row locks only make conflicting inserts queue
        alt inserted
            Note over S: leave the loop
        else F1.8g 23505 on idempotency_key_pk: a concurrent request committed the same key first (T6.2, D6-6)
            S->>DB: read the committed key row (fresh read-only tx)
            S-->>C: same hash: 201 + Idempotent-Replayed: true, different hash: 422 IDEMPOTENCY_KEY_REUSED (no retry, not a booking.conflict)
        else F1.8a 23P01 on one of our constraints, or 40P01 (ExclusionViolationClassifier, OQ-8)
            alt F1.8b vehicle clash (appointment_vehicle_no_overlap)
                S->>DB: read overlapping id (fresh read-only tx)
                S-->>C: 409 NOT_BOOKABLE [VEHICLE_ALREADY_BOOKED] + conflictingAppointmentId + suggestedStartTimes (F5), no retry (OQ-20)
            else F1.8c technician clash
                S->>DB: re-query free qualified technicians (fresh read-only tx, D3-1), keep those on shift (shifts from F1.6, T6.1), pick a random one (D3-4), keep the bay
            else F1.8d bay clash
                S->>DB: re-query free bays of the required type (fresh read-only tx, D3-1), pick a random one (D3-4), keep the technician
            else F1.8f deadlock 40P01 (safety net, D3-2)
                S->>S: same technician and bay
            end
            S-->>C: F1.8e nothing free or 10 attempts used: 409 NOT_BOOKABLE [SLOT_TAKEN_CONCURRENTLY] + suggestedStartTimes (F5) (OQ-6)
        else any other error
            S-->>C: rethrown, 500 INTERNAL_ERROR (OQ-8)
        end
    end
    S-->>W: AppointmentResponse (mapped in booking/service)
    W-->>C: F1.9 201 Created + Location /api/v1/appointments/{id}
    C->>W: F1.10 GET /api/v1/appointments/{id}
    W-->>C: 200 same body (404 NOT_FOUND if unknown)
```

Notes:
- The read-back for the 201 body runs after the retry loop, in its own read-only transaction: once an insert is committed, no later failure can repeat it.
- `autonumber` gives Mermaid's own arrow numbers; the `F1.x` labels are the step ids used in tests and reviews.
- Retry steps are sub-steps of F1.8: F1.8a classify, F1.8b vehicle, F1.8c technician, F1.8d bay, F1.8e give up, F1.8f deadlock, F1.8g same Idempotency-Key committed by a concurrent request (Phase 6).
- Idempotency-Key (Phase 6, T6.2, OQ-18, D6-4..D6-6): the key row is the first write of the attempt (V3), so a second request with the same key waits on `idempotency_key_pk` before it takes any row lock; if the first attempt rolls back (it lost a race), the waiting request books normally, otherwise it gets 23505 (F1.8g). Only a 201 stores a key: a refused request (400/404/409/422) leaves nothing, so the client can fix it and retry with the same key. A replay re-reads the appointment as it is now (CANCELLED after a cancel), counted as `booking.outcome{result=replayed}`. Closed window (D6-12, tech lead review): if the twin commits between F1.2a and F1.6, the pre-check sees the vehicle as booked; before that 409 leaves the service, the key is read once more (F5.2a in [f5-suggested-start-times.md](f5-suggested-start-times.md)): same hash -> replay, different -> 422, no key -> the 409. Tested in `BookingServiceTest.KeyRecheck`. `BookingAttemptListener.afterIdempotencyKeyInsert` (test seam, P-3) runs inside the attempt right after the key insert.
- Technician shifts (Phase 6, T6.1, OQ-11, D6-1..D6-3): a technician with shift rows counts in F1.6 and F1.8c only if the slot fits one of them; without rows the technician works the opening hours. Checked in the application only; an off-shift technician is "not available", so the reason stays NO_QUALIFIED_TECHNICIAN_AVAILABLE. `BookingAttemptListener` (test seam, P-3) is called before each attempt opens its transaction and after each clash; it is not drawn.
- Every NOT_BOOKABLE leaves `BookingService.book` through one catch that adds `suggestedStartTimes` (flow F5, D4-5), computed in a fresh read-only transaction after the write transactions have ended. With an Idempotency-Key the same catch first reads the key once more (F5.2a, D6-12).
- Duration (F1.4) and opening intervals (F1.5) are read through `SchedulingDataLoader.durationMinutes` / `openingIntervals`, shared with the day listing F4 (D4-3, Phase 4 review).
- The 409 arrow is drawn from the service for readability; the error body is rendered by `common/error/ApiExceptionHandler` (RFC 9457 + `code`).
- Observability wraps F1 and is not drawn (Phase 5, rule 8b): `common/observability/RequestIdFilter` runs before F1.1 (validated `X-Request-Id` in the MDC and the response header, also on every error body as `requestId`); `BookingService.book` starts the `booking.duration` timer before F1.3 and records exactly one `booking.outcome` and one log line when the call ends (201, 409 with suggestions, 404/400/422 from the service, or 500/503 classified by `ErrorCode.forUnexpected`, D5-11); each clash in F1.8a is counted in `booking.conflict{resource}` as soon as it is classified, before any follow-up query (D5-10), and logs one line with the action (replaced, retry_same, gave_up). All of it lives in `booking/service/BookingTelemetry` (D5-3..D5-5). F1.2's Spring MVC 400s never reach the service, so they are only in `http.server.requests`.
