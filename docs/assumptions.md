# Assumptions

Assumptions the brief does not settle, each with its reason. Decided assumptions from the open questions are listed with their OQ id; this file is the source for the assumptions section of the README and the design doc (T7.1, T7.2).

## Added in Phase 2 (tech lead, 2026-12-21)

- **G1: A start time equal to "now" counts as in the past (422 `START_TIME_IN_PAST`).** Reason: a job that starts this instant cannot be prepared for (bay, parts, technician), and "strictly after now" is one simple comparison with no grace period to explain. Code: `BookingRules.checkBookingWindow`.
- **G2: "At most 90 days ahead" means `start <= now + 90 days`; now + 90 days itself is allowed.** Reason: an inclusive bound matches how people read "up to 90 days", and the limit is measured on instants (UTC), so it does not shift with DST. Code: `BookingWindow.MAX_DAYS_AHEAD`, `BookingRules.checkBookingWindow`.
- **G3: Any vehicle can be booked at any dealership.** Reason: the brief links vehicles to customers, not to dealerships, and the schema has no vehicle-dealership relation; restricting it would invent a rule. Code: `BookingService.prepare` (no check).

## From decided open questions (summary, see open-questions.md)

- No holiday calendar; opening intervals never cross midnight (OQ-3).
- Technicians are available whenever their dealership is open; no shifts or absences yet (OQ-11, provisional).
- Every real-world UTC offset is a multiple of 15 minutes, so a local 15-minute grid is also a UTC grid (OQ-5, V1 comment).
- VIN check digit is not validated (OQ-13).
- The customer of an appointment is the vehicle's owner at booking time (OQ-14); no authentication.
