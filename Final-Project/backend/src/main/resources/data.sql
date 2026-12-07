-- Fixed, synthetic fixture. All rows are isolated under the read-only demo device.
INSERT INTO device (id, name) VALUES ('demo-pc', 'Synthetic demo PC')
ON CONFLICT (id) DO NOTHING;

INSERT INTO activity_session (id, device_id, label, started_at, ended_at)
VALUES
    ('d0000000-0000-4000-8000-000000000001', 'demo-pc', 'Reposo',
     '2026-01-01T14:00:00Z', '2026-01-01T14:04:00Z'),
    ('d0000000-0000-4000-8000-000000000002', 'demo-pc', 'Juego',
     '2026-01-01T14:06:00Z', '2026-01-01T14:10:00Z')
ON CONFLICT (id) DO NOTHING;

INSERT INTO telemetry_sample (device_id, sample_id, captured_at, cpu_pct, ram_pct,
                              gpu_pct, cpu_temp_c, gpu_temp_c, power_w, power_source, power_scope)
SELECT 'demo-pc',
       ('d1000000-0000-4000-8000-' || lpad((phase * 100 + sample)::text, 12, '0'))::uuid,
       '2026-01-01T14:00:00Z'::timestamptz + phase * interval '6 minutes' + sample * interval '10 seconds',
       CASE phase WHEN 0 THEN 7 + sample % 5 ELSE 37 + sample * 7 % 24 END,
       CASE phase WHEN 0 THEN 31 + sample / 8 ELSE 54 + sample / 4 END,
       CASE phase WHEN 0 THEN 3 + sample * 2 % 8 ELSE 64 + sample * 7 % 27 END,
       CASE phase WHEN 0 THEN 40 + sample * 3 % 5 ELSE 57 + sample / 2 + sample % 3 END,
       CASE phase WHEN 0 THEN 42 + sample % 4 ELSE 59 + sample / 2 + sample % 4 END,
       CASE phase WHEN 0 THEN 45 ELSE 165 END,
       'Synthetic GPU power source', 'GPU'
FROM generate_series(0, 1) AS phases(phase)
CROSS JOIN generate_series(0, 24) AS samples(sample)
ON CONFLICT (device_id, sample_id) DO NOTHING;
