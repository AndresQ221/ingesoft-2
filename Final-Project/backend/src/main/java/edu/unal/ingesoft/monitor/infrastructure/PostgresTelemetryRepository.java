package edu.unal.ingesoft.monitor.infrastructure;

import edu.unal.ingesoft.monitor.application.TelemetryRepository;
import edu.unal.ingesoft.monitor.application.TelemetryService.SampleConflict;
import edu.unal.ingesoft.monitor.domain.TelemetrySample;
import edu.unal.ingesoft.monitor.domain.PowerReading;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class PostgresTelemetryRepository implements TelemetryRepository {
    private final JdbcTemplate jdbc;

    public PostgresTelemetryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean deviceExists(String deviceId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM device WHERE id = ?)", Boolean.class, deviceId));
    }

    @Override
    public boolean insert(String deviceId, TelemetrySample sample) {
        PowerReading power = sample.power();
        int inserted = jdbc.update("""
                INSERT INTO telemetry_sample (device_id, sample_id, captured_at, cpu_pct, ram_pct,
                    power_w, power_source, power_scope, gpu_pct, cpu_temp_c, gpu_temp_c)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (device_id, sample_id) DO NOTHING
                """, deviceId, sample.sampleId(), sample.capturedAt().atOffset(ZoneOffset.UTC),
                sample.cpuPct(), sample.ramPct(), power == null ? null : power.watts(),
                power == null ? null : power.source(), power == null ? null : power.scope().name(),
                sample.gpuPct(), sample.cpuTempC(), sample.gpuTempC());
        if (inserted == 1) {
            return true;
        }
        TelemetrySample existing = jdbc.queryForObject("""
                SELECT sample_id, captured_at, cpu_pct, ram_pct, power_w, power_source, power_scope,
                       gpu_pct, cpu_temp_c, gpu_temp_c
                FROM telemetry_sample
                WHERE device_id = ? AND sample_id = ?
                """, this::readSample, deviceId, sample.sampleId());
        if (!sample.equals(existing)) {
            throw new SampleConflict();
        }
        return false;
    }

    @Override
    public List<TelemetrySample> latest(String deviceId, int limit) {
        return jdbc.query("""
                SELECT * FROM (
                    SELECT sample_id, captured_at, cpu_pct, ram_pct, power_w, power_source, power_scope,
                           gpu_pct, cpu_temp_c, gpu_temp_c
                    FROM telemetry_sample
                    WHERE device_id = ? ORDER BY captured_at DESC, sample_id DESC LIMIT ?
                ) recent ORDER BY captured_at, sample_id
                """, this::readSample, deviceId, limit);
    }

    @Override
    public List<TelemetrySample> between(String deviceId, Instant start, Instant end) {
        return jdbc.query("""
                SELECT sample_id, captured_at, cpu_pct, ram_pct, power_w, power_source, power_scope,
                       gpu_pct, cpu_temp_c, gpu_temp_c
                FROM telemetry_sample
                WHERE device_id = ? AND captured_at >= ? AND captured_at < ?
                ORDER BY captured_at, sample_id
                """, this::readSample, deviceId, start.atOffset(ZoneOffset.UTC), end.atOffset(ZoneOffset.UTC));
    }

    private TelemetrySample readSample(ResultSet row, int index) throws SQLException {
        return new TelemetrySample(row.getObject("sample_id", UUID.class),
                row.getObject("captured_at", OffsetDateTime.class).toInstant(),
                row.getDouble("cpu_pct"), row.getDouble("ram_pct"), readPower(row),
                row.getObject("gpu_pct", Double.class), row.getObject("cpu_temp_c", Double.class),
                row.getObject("gpu_temp_c", Double.class));
    }

    static PowerReading readPower(ResultSet row) throws SQLException {
        Double watts = row.getObject("power_w", Double.class);
        return watts == null ? null : new PowerReading(watts, row.getString("power_source"),
                PowerReading.Scope.valueOf(row.getString("power_scope")));
    }
}
