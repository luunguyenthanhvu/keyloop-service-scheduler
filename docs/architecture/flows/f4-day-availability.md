# F4 Day availability

Phase 4 (issue #7), T4.2/T4.3, OQ-7, D4-3, D4-4; technician shifts Phase 6 (issue #9, T6.1, OQ-11, D6-1..D6-3; tests in `ShiftApiIT`). Test: `F4FlowIT` names each step in its assertions; edge cases and T4.3 ("every listed start can be booked, and only those") are in `AvailabilityApiIT`; the engine without a database (DST fall back, horizon) in `SlotFinderTest`. Update this diagram in the same PR as any change to the flow (rule b).

```mermaid
sequenceDiagram
    autonumber
    actor C as Client
    participant W as booking/web<br/>AvailabilityController
    participant S as booking/service<br/>AvailabilityService
    participant L as SchedulingDataLoader
    participant F as SlotFinder
    participant R as BookingRules (Clock)
    participant DB as PostgreSQL

    C->>W: F4.1 GET /api/v1/dealerships/{id}/availability?serviceTypeId=&date=[&vehicleId=]
    W->>W: F4.2 Validate parameters (@Positive, ISO date) — 400 INVALID_REQUEST
    W->>S: day(id, serviceTypeId, date, vehicleId)
    Note over S,DB: read-only transaction
    S->>L: search(...)
    L->>DB: F4.3 Load dealership, service type, vehicle (404 NOT_FOUND, BR-2 order), duration override, opening intervals
    S->>F: day(search, date)
    F->>R: F4.4 Candidates: every 15-minute UTC instant of the local day, kept if on the local grid, in the booking window, inside one opening interval (same predicates as F1.5)
    Note over F: no candidate (closed, past, beyond the horizon) → [] without a query
    F->>L: dayLoad(search, range)
    L->>DB: F4.5 One query per resource type for the day: qualified technicians + busy times, bays of the type + busy times, the vehicle's busy times
    F->>L: shifts(dealershipId)
    L->>DB: F4.5 Technician shifts of the dealership (one query, T6.1)
    F->>F: F4.6 In memory: keep a candidate if some technician on shift (or without shift rows) and some bay have no overlapping busy time and the vehicle has none (TimeSlot.overlaps = P-2 half-open rule)
    F-->>S: bookable TimeSlots
    S-->>W: DayAvailabilityResponse
    W-->>C: F4.7 200 {date, timeZone, durationMinutes, startTimes[{startTime, endTime, localStartTime, localEndTime}]}
```

Notes:
- Results are not reservations (OQ-7): a listed start can be taken before it is booked; the booking then gets a 409 with suggestions (F5).
- Candidates walk UTC instants, so a DST day has 92 or 100 quarter hours. Local times carry their offset (D4-7), which tells apart the two 01:30 of a fall-back day.
- The overlap rule exists in JPQL (F1.6 pre-check, the F4.5 queries) and once in Java (`TimeSlot.overlaps`), because OQ-7 forbids one query per slot. T4.3 books every quarter hour of a day and checks that the listing and the booking agree.
- Every database read goes through `SchedulingDataLoader`; `SlotFinder` only computes (Phase 4 review).
- Query cost, measured with Hibernate statistics (`AvailabilityApiIT.QueryCount`): 5 statements for a closed day (the F4.3 lookups), 9 for an open day with `vehicleId` (+3 for F4.5, +1 for the shifts since Phase 6), 7 without `vehicleId` (OQ-23). The shift query runs only when the day has a candidate, and its cost does not depend on how many technicians have shifts (`ShiftApiIT.QueryCount`).
- Shifts (Phase 6, D6-1): a technician with shift rows covers a candidate only if it fits one shift of that local weekday; a technician without rows works the opening hours. The same predicate (`TechnicianShifts.allows`) is used by the booking pre-check and retry (F1.6, F1.8c), so T4.3 still holds (`ShiftApiIT.ListedMeansBookableWithShifts`).
