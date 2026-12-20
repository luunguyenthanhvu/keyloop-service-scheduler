-- Unified Service Scheduler: baseline schema.
-- Decisions referenced: OQ-1 (UTC instants + dealership IANA zone), OQ-2 (half-open intervals),
-- OQ-4/OQ-5 (fixed duration, 15-minute grid), OQ-9/OQ-10 (skills, bay types),
-- OQ-12 (resources belong to one dealership), OQ-16/OQ-19 (CONFIRMED/CANCELLED),
-- OQ-17/OQ-20 (double booking prevented by the database).

CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE dealership (
    id          BIGSERIAL PRIMARY KEY,
    name        VARCHAR(120) NOT NULL,
    time_zone   VARCHAR(64)  NOT NULL          -- IANA zone id, e.g. Asia/Ho_Chi_Minh (OQ-1)
);

CREATE TABLE skill (
    id    BIGSERIAL PRIMARY KEY,
    code  VARCHAR(50)  NOT NULL,
    name  VARCHAR(120) NOT NULL,
    CONSTRAINT skill_code_uk UNIQUE (code)
);

CREATE TABLE service_type (
    id                BIGSERIAL PRIMARY KEY,
    code              VARCHAR(50)  NOT NULL,
    name              VARCHAR(120) NOT NULL,
    duration_minutes  INTEGER      NOT NULL,
    required_skill_id BIGINT       NOT NULL REFERENCES skill (id),
    required_bay_type VARCHAR(30)  NOT NULL,
    CONSTRAINT service_type_code_uk UNIQUE (code),
    -- OQ-4 + OQ-5: positive and on the 15-minute grid (SlotGrid.MINUTES).
    -- Changing SlotGrid.MINUTES requires a new migration for this check.
    CONSTRAINT service_type_duration_on_grid CHECK (duration_minutes > 0 AND duration_minutes % 15 = 0),
    CONSTRAINT service_type_bay_type_ck CHECK (required_bay_type IN ('GENERAL', 'EV', 'ALIGNMENT'))
);

CREATE TABLE service_bay (
    id             BIGSERIAL PRIMARY KEY,
    dealership_id  BIGINT       NOT NULL REFERENCES dealership (id),
    name           VARCHAR(120) NOT NULL,
    bay_type       VARCHAR(30)  NOT NULL,
    CONSTRAINT service_bay_type_ck CHECK (bay_type IN ('GENERAL', 'EV', 'ALIGNMENT'))
);
CREATE INDEX service_bay_dealership_idx ON service_bay (dealership_id, bay_type);

CREATE TABLE technician (
    id             BIGSERIAL PRIMARY KEY,
    dealership_id  BIGINT       NOT NULL REFERENCES dealership (id),
    name           VARCHAR(120) NOT NULL
);
CREATE INDEX technician_dealership_idx ON technician (dealership_id);

CREATE TABLE technician_skill (
    technician_id  BIGINT NOT NULL REFERENCES technician (id),
    skill_id       BIGINT NOT NULL REFERENCES skill (id),
    PRIMARY KEY (technician_id, skill_id)
);
CREATE INDEX technician_skill_skill_idx ON technician_skill (skill_id);

CREATE TABLE customer (
    id     BIGSERIAL PRIMARY KEY,
    name   VARCHAR(120) NOT NULL,
    email  VARCHAR(200),
    phone  VARCHAR(40)
);

CREATE TABLE vehicle (
    id                 BIGSERIAL PRIMARY KEY,
    vin                VARCHAR(17)  NOT NULL,
    make               VARCHAR(60)  NOT NULL,
    model              VARCHAR(60)  NOT NULL,
    model_year         INTEGER,
    owner_customer_id  BIGINT       NOT NULL REFERENCES customer (id),   -- OQ-14
    CONSTRAINT vehicle_vin_uk UNIQUE (vin),
    -- OQ-13: 17 characters, letters I, O and Q are never used in a VIN.
    CONSTRAINT vehicle_vin_format_ck CHECK (vin ~ '^[A-HJ-NPR-Z0-9]{17}$')
);

CREATE TABLE appointment (
    id               BIGSERIAL PRIMARY KEY,
    dealership_id    BIGINT      NOT NULL REFERENCES dealership (id),
    customer_id      BIGINT      NOT NULL REFERENCES customer (id),     -- snapshot of the vehicle owner (OQ-14)
    vehicle_id       BIGINT      NOT NULL REFERENCES vehicle (id),
    service_type_id  BIGINT      NOT NULL REFERENCES service_type (id),
    technician_id    BIGINT      NOT NULL REFERENCES technician (id),
    service_bay_id   BIGINT      NOT NULL REFERENCES service_bay (id),
    start_at         TIMESTAMPTZ NOT NULL,
    end_at           TIMESTAMPTZ NOT NULL,                              -- snapshot: start + duration at booking time (OQ-4)
    status           VARCHAR(20) NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL,
    cancelled_at     TIMESTAMPTZ,
    CONSTRAINT appointment_status_ck CHECK (status IN ('CONFIRMED', 'CANCELLED')),
    CONSTRAINT appointment_interval_ck CHECK (end_at > start_at),

    -- REQ-2.8 / OQ-17: the database is the final judge of double booking.
    -- Half-open ranges '[)' mean back-to-back appointments do not clash (OQ-2).
    -- Only CONFIRMED rows take part, so cancelling frees the slot (OQ-19).
    -- The constraint names are read by the application to decide which resource to replace (OQ-8).
    CONSTRAINT appointment_technician_no_overlap EXCLUDE USING gist (
        technician_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&
    ) WHERE (status = 'CONFIRMED'),
    CONSTRAINT appointment_bay_no_overlap EXCLUDE USING gist (
        service_bay_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&
    ) WHERE (status = 'CONFIRMED'),
    CONSTRAINT appointment_vehicle_no_overlap EXCLUDE USING gist (            -- OQ-20
        vehicle_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&
    ) WHERE (status = 'CONFIRMED')
);
-- The availability pre-check uses the same predicate (resource id = and tstzrange(...) && with
-- status = 'CONFIRMED'), so it can use the GiST indexes behind the exclusion constraints and
-- can never disagree with them about what "overlap" means.
CREATE INDEX appointment_dealership_start_idx ON appointment (dealership_id, start_at);
