# F5 Suggested start times

Phase 4 (issue #7), T4.4, OQ-6, D4-5, D4-6; technician shifts Phase 6 (issue #9, T6.1; `ShiftApiIT`); second Idempotency-Key lookup F5.2a Phase 6 review (D6-12; `BookingServiceTest.KeyRecheck`). Test: `F5FlowIT` names each step in its assertions; cases (rollover, horizon, vehicle clash, nothing found) are in `SuggestionsApiIT`; the race path in `BookingConcurrencyIT` (`raceCarriesSuggestions`). Update this diagram in the same PR as any change to the flow (rule b).

```mermaid
sequenceDiagram
    autonumber
    actor C as Client
    participant S as booking/service<br/>BookingService
    participant L as SchedulingDataLoader
    participant F as SlotFinder
    participant DB as PostgreSQL

    C->>S: F5.1 F1 ends in NOT_BOOKABLE: pre-check (F1.6), vehicle clash (F1.8b) or lost race (F1.8e)
    S->>S: F5.2 book() catches the NOT_BOOKABLE in one place, after every write transaction has ended (no row lock held)
    opt F5.2a request has an Idempotency-Key (T6.2, D6-12)
        S->>DB: read idempotency_key by key once more (fresh read-only tx)
        S-->>C: committed by a twin after F1.2a: same hash -> 201 + Idempotent-Replayed (no 409), different hash -> 422 IDEMPOTENCY_KEY_REUSED
    end
    Note over S,DB: fresh read-only transaction
    S->>L: F5.3 search(dealership, service type, the request's vehicle) — the F4.3 lookups
    S->>F: suggestions(search, desired start, 3)
    loop F5.4 day by day from the desired local date to the horizon (OQ-21), until 3 found
        F->>F: candidates strictly after the desired start (F4.4), none → next day, no query
        F->>L: dayLoad (F4.5)
        L->>DB: one query per resource type
        Note over F: no qualified technician or no bay of the type at all → stop, []
        F->>L: shifts, once per walk, at the first day with candidates (T6.1)
        F->>F: keep the free ones, technicians on shift only (F4.6)
    end
    F-->>S: up to 3 TimeSlots
    S-->>C: F5.5 409 NOT_BOOKABLE {reasons, conflictingAppointmentId?, suggestedStartTimes: [≤ 3], [] if none}
    C->>S: F5.6 POST /api/v1/appointments with a suggested start (F1)
    S-->>C: 201 Created (unless taken meanwhile: suggestions are not reservations)
```

Notes:
- Only NOT_BOOKABLE 409s carry `suggestedStartTimes`; 400/404/422 and the cancel 409 never do (D4-5).
- F5.2a (D6-12): a keyed request whose twin committed after the first lookup (F1.2a) would otherwise get a 409 naming its own booking; the second lookup turns that into the replay. It runs before the suggestions, so a replay costs no suggestion queries.
- Cost (D4-6, OQ-23): 3 queries per open day loaded up to the horizon, so 3 × 91 = 273 in the worst case (every day open, nothing free for 90 days); usually 3. Phase 6 adds one shift query per walk, not per day (274 worst case). Measured: one more open day loaded = exactly 3 more statements (`SuggestionsApiIT.suggestionCostPerDay`). A dealership with no qualified technician or no bay of the type stops after the first open day.
