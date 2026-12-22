-- V3: Idempotency-Key for POST /api/v1/appointments (Phase 6, T6.2, issue #9).
-- Decisions referenced: OQ-18, D6-4, D6-5, D6-6 (docs/open-questions.md, CLAUDE.md).
-- Never edit this file once applied; schema changes go through a new migration.
--
-- Write order inside ONE insert-attempt transaction (BookingService, D6-4):
--   1. INSERT the key row with appointment_id NULL. It is the first write of the attempt, so a second request with
--      the same key waits on idempotency_key_pk before it takes any D3-3 row lock;
--   2. lock the vehicle, technician and bay rows (D3-3);
--   3. INSERT the appointment;
--   4. UPDATE idempotency_key SET appointment_id = <the new id>.
-- Invariant: a COMMITTED row always has appointment_id set. Steps 1-4 are one transaction, so a NULL is visible only
-- inside the attempt that wrote it, and a failed attempt rolls back the key together with the appointment. PostgreSQL
-- cannot defer a NOT NULL check, so the column is nullable and the invariant is kept by that write order
-- (tested in IdempotencyConcurrencyIT).
--
-- A second request with the same key waits on the primary key until the first attempt ends:
--   committed   -> 23505 on idempotency_key_pk: same request_hash -> replay the 201, different -> 422 (D6-6);
--   rolled back -> its own insert succeeds and it books normally.
-- Only successful bookings are stored (D6-5): a refused request (400/404/409/422) leaves no row.
-- No expiry (TTL) in this phase: future extension.

CREATE TABLE idempotency_key (
    key             varchar(64) NOT NULL,
    request_hash    char(64)    NOT NULL,              -- SHA-256 (hex) of the canonical request, not the raw bytes (D6-4)
    appointment_id  bigint      REFERENCES appointment (id),  -- NULL only inside the attempt transaction, see above
    created_at      timestamptz NOT NULL DEFAULT now(),
    -- Read by name (never by message text): 23505 on this constraint -> replay or 422 (D6-6).
    CONSTRAINT idempotency_key_pk     PRIMARY KEY (key),
    -- The same format as X-Request-Id (D5-1); the API checks it first (400), this is the guard.
    CONSTRAINT idempotency_key_format CHECK (key ~ '^[A-Za-z0-9-]{1,64}$')
);
