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
