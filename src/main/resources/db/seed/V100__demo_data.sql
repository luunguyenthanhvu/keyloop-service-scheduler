-- V100: demo data (Phase 1, T1.2). Loaded ONLY with the `demo` profile
-- (application-demo.properties adds classpath:db/seed to spring.flyway.locations).
-- Tests never load this file except DemoSeedTest; they create their own data (OQ-15).
--
-- Ids are explicit so cURL examples and docs can refer to them; the identity sequences are
-- moved past them at the end of this file.
--
-- Scenario map (what each row is for):
--   S1  Happy path in both dealerships: qualified technician + compatible bay exist for every service type.
--   S2  REQ-2.4: a technician who is free but NOT qualified for EV work (Carol in London, Hoa in Ho Chi Minh).
--   S3  OQ-10:  bays that are free but of the WRONG type for EV work (every GENERAL bay; London also has
--               two EV bays so a second EV booking at the same time fails only on the technician, not the bay).
--   S4  OQ-3:   different opening hours per dealership; Ho Chi Minh has a lunch break and opens on Saturday;
--               Sunday has no row in either dealership, so it is closed.
--   S5  OQ-4:   ANNUAL_SERVICE takes 150 minutes in Ho Chi Minh instead of the 120-minute default.
--   S6  OQ-1:   two time zones (UTC+0/+1 with DST, UTC+7 without DST).

-- ---------------------------------------------------------------------------
-- Dealerships (S6)
-- ---------------------------------------------------------------------------
INSERT INTO dealership (id, name, time_zone) VALUES
    (1, 'Keyloop Demo London',        'Europe/London'),
    (2, 'Keyloop Demo Ho Chi Minh',   'Asia/Ho_Chi_Minh');

-- ---------------------------------------------------------------------------
-- Opening hours (S4). day_of_week: 1 = Monday .. 7 = Sunday. Times are local to the dealership.
-- Ids are left to the identity column.
-- ---------------------------------------------------------------------------
-- London: Monday to Friday 08:00-17:00, one interval per day.
INSERT INTO dealership_opening_hours (dealership_id, day_of_week, opens, closes) VALUES
    (1, 1, '08:00', '17:00'),
    (1, 2, '08:00', '17:00'),
    (1, 3, '08:00', '17:00'),
    (1, 4, '08:00', '17:00'),
    (1, 5, '08:00', '17:00');

-- Ho Chi Minh: Monday to Saturday 08:00-12:00 and 13:00-17:30 (lunch break 12:00-13:00).
INSERT INTO dealership_opening_hours (dealership_id, day_of_week, opens, closes) VALUES
    (2, 1, '08:00', '12:00'), (2, 1, '13:00', '17:30'),
    (2, 2, '08:00', '12:00'), (2, 2, '13:00', '17:30'),
    (2, 3, '08:00', '12:00'), (2, 3, '13:00', '17:30'),
    (2, 4, '08:00', '12:00'), (2, 4, '13:00', '17:30'),
    (2, 5, '08:00', '12:00'), (2, 5, '13:00', '17:30'),
    (2, 6, '08:00', '12:00'), (2, 6, '13:00', '17:30');

-- ---------------------------------------------------------------------------
-- Skills and service types: together they cover all three bay types (S1)
-- ---------------------------------------------------------------------------
INSERT INTO skill (id, code, name) VALUES
    (1, 'GENERAL_MAINTENANCE', 'General maintenance'),
    (2, 'EV_HIGH_VOLTAGE',     'Electric vehicle high-voltage systems'),
    (3, 'WHEEL_ALIGNMENT',     'Wheel alignment');

INSERT INTO service_type (id, code, name, default_duration_minutes, required_skill_id, required_bay_type) VALUES
    (1, 'OIL_CHANGE',       'Oil and filter change',      60, 1, 'GENERAL'),
    (2, 'ANNUAL_SERVICE',   'Annual service',            120, 1, 'GENERAL'),
    (3, 'EV_BATTERY_CHECK', 'EV battery health check',    90, 2, 'EV'),
    (4, 'WHEEL_ALIGNMENT',  'Four-wheel alignment',       60, 3, 'ALIGNMENT');

-- S5: Ho Chi Minh overrides ANNUAL_SERVICE (120 -> 150 minutes). London uses the default.
INSERT INTO dealership_service_duration (dealership_id, service_type_id, duration_minutes) VALUES
    (2, 2, 150);

-- ---------------------------------------------------------------------------
-- Service bays
-- ---------------------------------------------------------------------------
INSERT INTO service_bay (id, dealership_id, name, bay_type) VALUES
    -- London
    (1, 1, 'LDN General 1', 'GENERAL'),    -- S1 for OIL_CHANGE / ANNUAL_SERVICE; S3: free but wrong type for EV
    (2, 1, 'LDN General 2', 'GENERAL'),    -- S3: free but wrong type for EV
    (3, 1, 'LDN EV 1',      'EV'),         -- S1 for EV_BATTERY_CHECK
    (4, 1, 'LDN EV 2',      'EV'),         -- S2: keeps an EV bay free when Alice is busy, so only the technician is missing
    (5, 1, 'LDN Alignment', 'ALIGNMENT'),  -- S1 for WHEEL_ALIGNMENT
    -- Ho Chi Minh
    (6, 2, 'HCM General 1', 'GENERAL'),    -- S1; S3: free but wrong type for EV
    (7, 2, 'HCM EV 1',      'EV'),         -- S1 for EV_BATTERY_CHECK
    (8, 2, 'HCM Alignment', 'ALIGNMENT');  -- S1 for WHEEL_ALIGNMENT

-- ---------------------------------------------------------------------------
-- Technicians and their skills
-- ---------------------------------------------------------------------------
INSERT INTO technician (id, dealership_id, name) VALUES
    (1, 1, 'Alice Turner'),    -- London: general + EV (the only EV-qualified technician in London)
    (2, 1, 'Ben Clarke'),      -- London: general + alignment
    (3, 1, 'Carol Hughes'),    -- London: general only -> S2 (free but not qualified for EV)
    (4, 2, 'Nguyen Van An'),   -- Ho Chi Minh: general + EV + alignment
    (5, 2, 'Tran Thi Hoa');    -- Ho Chi Minh: general only -> S2 (free but not qualified for EV)

INSERT INTO technician_skill (technician_id, skill_id) VALUES
    (1, 1), (1, 2),
    (2, 1), (2, 3),
    (3, 1),
    (4, 1), (4, 2), (4, 3),
    (5, 1);

-- ---------------------------------------------------------------------------
-- Customers and vehicles (OQ-13, OQ-14). VINs: 17 characters, upper case, no I/O/Q.
-- ---------------------------------------------------------------------------
INSERT INTO customer (id, full_name, email, phone) VALUES
    (1, 'Emma Wilson',   'emma.wilson@example.com',  '+44 20 7946 0001'),
    (2, 'James Patel',   'james.patel@example.com',  '+44 20 7946 0002'),
    (3, 'Le Minh Chau',  'minh.chau@example.com',    '+84 28 3822 0003'),
    (4, 'Pham Quoc Bao', 'quoc.bao@example.com',     '+84 28 3822 0004');

INSERT INTO vehicle (id, vin, owner_customer_id, make, model) VALUES
    (1, 'WVWZZZ1JZXW000001', 1, 'Volkswagen', 'Golf'),      -- petrol: OIL_CHANGE / ANNUAL_SERVICE demos
    (2, '5YJ3E1EA7KF317000', 1, 'Tesla',      'Model 3'),   -- EV: EV_BATTERY_CHECK demos (same owner, two cars)
    (3, 'SALGA2EF8EA123456', 2, 'Land Rover', 'Range Rover'),
    (4, 'JN1AZ4EH8DM430111', 3, 'Nissan',     'Leaf'),      -- EV in Ho Chi Minh
    (5, 'MHFXW8EM1K2345678', 4, 'Toyota',     'Vios');

-- ---------------------------------------------------------------------------
-- Move identity sequences past the explicit ids so later inserts do not collide.
-- (dealership_opening_hours used generated ids; appointment has no rows.)
-- ---------------------------------------------------------------------------
SELECT setval(pg_get_serial_sequence('dealership',   'id'), (SELECT max(id) FROM dealership));
SELECT setval(pg_get_serial_sequence('skill',        'id'), (SELECT max(id) FROM skill));
SELECT setval(pg_get_serial_sequence('service_type', 'id'), (SELECT max(id) FROM service_type));
SELECT setval(pg_get_serial_sequence('service_bay',  'id'), (SELECT max(id) FROM service_bay));
SELECT setval(pg_get_serial_sequence('technician',   'id'), (SELECT max(id) FROM technician));
SELECT setval(pg_get_serial_sequence('customer',     'id'), (SELECT max(id) FROM customer));
SELECT setval(pg_get_serial_sequence('vehicle',      'id'), (SELECT max(id) FROM vehicle));
