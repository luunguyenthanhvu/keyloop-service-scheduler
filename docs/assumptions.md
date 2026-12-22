# Assumptions

Assumptions the brief does not settle, each with its reason. Decided assumptions from the open questions are listed with their OQ id; this file is the source for the assumptions section of the README and the design doc (T7.1, T7.2).

## Added in Phase 2 (tech lead, 2026-12-21)

- **G1: A start time equal to "now" counts as in the past (422 `START_TIME_IN_PAST`).** Reason: a job that starts this instant cannot be prepared for (bay, parts, technician), and "strictly after now" is one simple comparison with no grace period to explain. Code: `BookingRules.checkBookingWindow`.
- **G2: "At most 90 days ahead" means `start <= now + 90 days`; now + 90 days itself is allowed.** Reason: an inclusive bound matches how people read "up to 90 days", and the limit is measured on instants (UTC), so it does not shift with DST. Code: `BookingWindow.MAX_DAYS_AHEAD`, `BookingRules.checkBookingWindow`.
- **G3: Any vehicle can be booked at any dealership.** Reason: the brief links vehicles to customers, not to dealerships, and the schema has no vehicle-dealership relation; restricting it would invent a rule. Code: `BookingService.prepare` (no check).

## From decided open questions (summary, see open-questions.md)

- No holiday calendar; opening intervals never cross midnight (OQ-3).
- A technician without shift rows is available whenever the dealership is open; with shift rows only inside them (OQ-11, Phase 6, D6-1). No absences.
- Every real-world UTC offset is a multiple of 15 minutes, so a local 15-minute grid is also a UTC grid (OQ-5, V1 comment).
- VIN check digit is not validated (OQ-13).
- The customer of an appointment is the vehicle's owner at booking time (OQ-14); no authentication.

## Phase 6 (2026-12-22)

- **Idempotency keys never expire** and are stored only for successful bookings (D6-4, D6-5). A replay returns the appointment as it is now, not a stored copy of the first response.
- **Shifts are checked by the application only** (D6-3): a shift edited between the pre-check and the insert can let one off-shift booking through; double booking is still impossible (exclusion constraints).

## Future extensions (collected for the design doc, T7.1)

- **Create customer and vehicle endpoints** (OQ-13 NICE-TO-HAVE, T6.3, cut by the tech lead on 2026-12-22). Designed but not built: feature `customer` (`customer/web`, `customer/service`) with `POST`/`GET /api/v1/customers` and `/api/v1/vehicles`; VIN rule in one constant equal to the `vehicle_vin_format` CHECK, lower case -> 400; duplicate VIN -> 409 mapped from `vehicle_vin_unique` by constraint name; ArchUnit rules keeping `customer` and `booking` apart (D6-7, D6-8).
- **Keep the VIN out of the logs** once an endpoint can insert vehicles: Hibernate logs every SQL error at WARN under `org.hibernate.orm.jdbc.error`, including PostgreSQL's detail (`Key (vin)=(...) already exists`). Raise that category to ERROR, with a test that creates a real duplicate VIN and asserts the VIN is absent; the PostgreSQL server log keeps the detail too (log settings or masking). Not done in Phase 6 because nothing can produce a duplicate VIN yet, so the setting would have no test (tech lead, 2026-12-22).
- **Idempotency-Key expiry** (TTL plus a cleanup job) and optionally **storing the original 201 body** (`response_body jsonb`) for a byte-identical replay (D6-5).
- **Technician absences** on specific dates (OQ-11) and a **buffer between jobs** (OQ-2).
