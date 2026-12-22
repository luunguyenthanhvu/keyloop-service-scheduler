-- V101: demo technician shifts (Phase 6, T6.1, issue #9). Loaded ONLY with the `demo` profile, like V100.
-- V100 is never edited; new demo rows go into a new seed migration.
--
-- Scenario map (continues V100):
--   S7  OQ-11, D6-1: Alice Turner (id 1), the only EV-qualified technician in London, works Monday to Friday
--       08:00-13:00 London time, shorter than the opening hours (08:00-17:00). EV_BATTERY_CHECK (90 min) in London:
--       10:00 is bookable (as in docs/curl-examples.md); 14:00 is refused with 409 NO_QUALIFIED_TECHNICIAN_AVAILABLE
--       although both EV bays are free, and the day listing stops at 11:30 (the last start that ends by 13:00).
--       Every other technician has no shift row and works whenever the dealership is open (D6-1).
INSERT INTO technician_shift (technician_id, day_of_week, starts, ends) VALUES
    (1, 1, '08:00', '13:00'),
    (1, 2, '08:00', '13:00'),
    (1, 3, '08:00', '13:00'),
    (1, 4, '08:00', '13:00'),
    (1, 5, '08:00', '13:00');
