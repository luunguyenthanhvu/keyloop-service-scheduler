-- Demo reference data (OQ-15). Loaded only by the default run profile (spring.flyway.locations
-- includes classpath:db/seed). Integration tests do NOT load it; they create their own data.

INSERT INTO dealership (id, name, time_zone) VALUES
    (1, 'Keyloop Demo Motors Saigon',  'Asia/Ho_Chi_Minh'),
    (2, 'Keyloop Demo Motors Reading', 'Europe/London');

INSERT INTO skill (id, code, name) VALUES
    (1, 'GENERAL_SERVICE',  'General servicing'),
    (2, 'EV_HIGH_VOLTAGE',  'EV high-voltage systems'),
    (3, 'WHEEL_ALIGNMENT',  'Wheel alignment');

INSERT INTO service_type (id, code, name, duration_minutes, required_skill_id, required_bay_type) VALUES
    (1, 'OIL_CHANGE',       'Oil and filter change',  60, 1, 'GENERAL'),
    (2, 'FULL_SERVICE',     'Full service',          180, 1, 'GENERAL'),
    (3, 'EV_BATTERY_CHECK', 'EV battery health check', 90, 2, 'EV'),
    (4, 'WHEEL_ALIGNMENT',  'Four-wheel alignment',    45, 3, 'ALIGNMENT');

INSERT INTO service_bay (id, dealership_id, name, bay_type) VALUES
    (1, 1, 'Bay 1',          'GENERAL'),
    (2, 1, 'Bay 2',          'GENERAL'),
    (3, 1, 'EV Bay',         'EV'),
    (4, 1, 'Alignment Rig',  'ALIGNMENT'),
    (5, 2, 'Bay A',          'GENERAL'),
    (6, 2, 'EV Bay R',       'EV');

INSERT INTO technician (id, dealership_id, name) VALUES
    (1, 1, 'Minh Tran'),      -- general + EV
    (2, 1, 'Lan Nguyen'),     -- general only: free but unqualified for EV work (REQ-2.4 demo)
    (3, 1, 'Huy Pham'),       -- general + alignment
    (4, 2, 'Oliver Smith'),   -- general only
    (5, 2, 'Amelia Jones');   -- general + EV

INSERT INTO technician_skill (technician_id, skill_id) VALUES
    (1, 1), (1, 2),
    (2, 1),
    (3, 1), (3, 3),
    (4, 1),
    (5, 1), (5, 2);

INSERT INTO customer (id, name, email, phone) VALUES
    (1, 'Nguyen Van An',  'an.nguyen@example.com',  '+84 90 000 0001'),
    (2, 'Tran Thi Binh',  'binh.tran@example.com',  '+84 90 000 0002'),
    (3, 'James Walker',   'james.walker@example.com', '+44 7700 900001');

INSERT INTO vehicle (id, vin, make, model, model_year, owner_customer_id) VALUES
    (1, '1HGCM82633A004352', 'Honda',      'Accord',  2023, 1),
    (2, '5YJ3E1EA7KF317000', 'Tesla',      'Model 3', 2024, 1),
    (3, 'JTDKB20U793500001', 'Toyota',     'Prius',   2022, 2),
    (4, 'WVWZZZ1KZ6W612305', 'Volkswagen', 'Golf',    2021, 3),
    (5, 'WBA8E9G51GNT40001', 'BMW',        '320i',    2020, 3);

-- Keep sequences ahead of the explicit ids above.
SELECT setval('dealership_id_seq',   (SELECT MAX(id) FROM dealership));
SELECT setval('skill_id_seq',        (SELECT MAX(id) FROM skill));
SELECT setval('service_type_id_seq', (SELECT MAX(id) FROM service_type));
SELECT setval('service_bay_id_seq',  (SELECT MAX(id) FROM service_bay));
SELECT setval('technician_id_seq',   (SELECT MAX(id) FROM technician));
SELECT setval('customer_id_seq',     (SELECT MAX(id) FROM customer));
SELECT setval('vehicle_id_seq',      (SELECT MAX(id) FROM vehicle));
