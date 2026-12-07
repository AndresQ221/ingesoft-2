CREATE TABLE IF NOT EXISTS device (
    id varchar(64) PRIMARY KEY,
    name text NOT NULL
);

CREATE TABLE IF NOT EXISTS telemetry_sample (
    device_id varchar(64) NOT NULL REFERENCES device(id),
    sample_id uuid NOT NULL,
    captured_at timestamptz NOT NULL,
    cpu_pct double precision NOT NULL CHECK (cpu_pct BETWEEN 0 AND 100),
    ram_pct double precision NOT NULL CHECK (ram_pct BETWEEN 0 AND 100),
    PRIMARY KEY (device_id, sample_id)
);

CREATE INDEX IF NOT EXISTS telemetry_by_device_and_time
    ON telemetry_sample (device_id, captured_at DESC, sample_id DESC);

INSERT INTO device (id, name) VALUES ('local-pc', 'Local PC')
ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS activity_session (
    id uuid PRIMARY KEY,
    device_id varchar(64) NOT NULL REFERENCES device(id),
    label varchar(80) NOT NULL CHECK (btrim(label) <> ''),
    started_at timestamptz NOT NULL,
    ended_at timestamptz CHECK (ended_at > started_at)
);

CREATE UNIQUE INDEX IF NOT EXISTS one_open_session_per_device
    ON activity_session (device_id) WHERE ended_at IS NULL;

CREATE INDEX IF NOT EXISTS sessions_by_device_and_start
    ON activity_session (device_id, started_at DESC, id DESC);

ALTER TABLE telemetry_sample
    ADD COLUMN IF NOT EXISTS power_w double precision,
    ADD COLUMN IF NOT EXISTS power_source text,
    ADD COLUMN IF NOT EXISTS power_scope text,
    ADD COLUMN IF NOT EXISTS gpu_pct double precision CHECK (gpu_pct BETWEEN 0 AND 100);

ALTER TABLE telemetry_sample
    ADD COLUMN IF NOT EXISTS cpu_temp_c double precision CHECK (cpu_temp_c BETWEEN -100 AND 200),
    ADD COLUMN IF NOT EXISTS gpu_temp_c double precision CHECK (gpu_temp_c BETWEEN -100 AND 200);
