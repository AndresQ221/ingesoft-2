package edu.unal.ingesoft.monitor.infrastructure;

import edu.unal.ingesoft.monitor.application.SessionRepository;
import edu.unal.ingesoft.monitor.domain.ActivitySession;
import edu.unal.ingesoft.monitor.domain.EnergyCalculator;
import edu.unal.ingesoft.monitor.domain.EnergyCalculator.TimedPower;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class PostgresSessionRepository implements SessionRepository {
    private final JdbcTemplate jdbc;

    public PostgresSessionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ActivitySession> start(String deviceId, String label) {
        return jdbc.query("""
                INSERT INTO activity_session (id, device_id, label, started_at)
                VALUES (?, ?, ?, clock_timestamp())
                ON CONFLICT (device_id) WHERE ended_at IS NULL DO NOTHING
                RETURNING id, label, started_at, ended_at
                """, this::readSession, UUID.randomUUID(), deviceId, label).stream().findFirst();
    }

    @Override
    public Optional<ActivitySession> close(String deviceId, UUID id) {
        return jdbc.query("""
                UPDATE activity_session
                SET ended_at = COALESCE(ended_at, GREATEST(clock_timestamp(), started_at + interval '1 microsecond'))
                WHERE device_id = ? AND id = ?
                RETURNING id, label, started_at, ended_at
                """, this::readSession, deviceId, id).stream().findFirst();
    }

    @Override
    public List<ActivitySession> list(String deviceId) {
        return jdbc.query("""
                SELECT id, label, started_at, ended_at FROM activity_session
                WHERE device_id = ? ORDER BY started_at DESC, id DESC
                """, this::readSession, deviceId);
    }

    @Override
    public Optional<ActivitySession> find(String deviceId, UUID id) {
        return jdbc.query("""
                SELECT id, label, started_at, ended_at FROM activity_session WHERE device_id = ? AND id = ?
                """, this::readSession, deviceId, id).stream().findFirst();
    }

    @Override
    public Optional<SessionStats> stats(String deviceId, UUID id) {
        return jdbc.query("""
                SELECT s.id, s.label, s.started_at, s.ended_at, COUNT(t.sample_id) AS sample_count,
                       AVG(t.cpu_pct) AS avg_cpu, MAX(t.cpu_pct) AS peak_cpu,
                       AVG(t.ram_pct) AS avg_ram, MAX(t.ram_pct) AS peak_ram,
                       AVG(t.gpu_pct) AS avg_gpu, MAX(t.gpu_pct) AS peak_gpu, COUNT(t.gpu_pct) AS gpu_sample_count,
                       AVG(t.cpu_temp_c) AS avg_cpu_temp, MAX(t.cpu_temp_c) AS peak_cpu_temp,
                       AVG(t.gpu_temp_c) AS avg_gpu_temp, MAX(t.gpu_temp_c) AS peak_gpu_temp,
                       COUNT(t.cpu_temp_c) AS cpu_temp_count, COUNT(t.gpu_temp_c) AS gpu_temp_count
                FROM activity_session s
                LEFT JOIN telemetry_sample t ON t.device_id = s.device_id
                  AND t.captured_at >= s.started_at AND t.captured_at < s.ended_at
                WHERE s.device_id = ? AND s.id = ?
                GROUP BY s.id
                """, (row, index) -> new SessionStats(readSession(row, index), row.getLong("sample_count"),
                    new Metrics(row.getObject("avg_cpu", Double.class), row.getObject("peak_cpu", Double.class),
                        row.getObject("avg_ram", Double.class), row.getObject("peak_ram", Double.class),
                        row.getObject("avg_gpu", Double.class), row.getObject("peak_gpu", Double.class),
                        row.getObject("avg_cpu_temp", Double.class), row.getObject("peak_cpu_temp", Double.class),
                        row.getObject("avg_gpu_temp", Double.class), row.getObject("peak_gpu_temp", Double.class)),
                    row.getLong("gpu_sample_count"), row.getLong("cpu_temp_count"), row.getLong("gpu_temp_count")),
                    deviceId, id).stream().findFirst();
    }

    @Override
    public List<TimedPower> powerReadings(String deviceId, ActivitySession session) {
        return jdbc.query("""
                SELECT captured_at, power_w, power_source, power_scope FROM telemetry_sample
                WHERE device_id = ? AND captured_at BETWEEN ? AND ?
                ORDER BY captured_at, sample_id
                """, (row, index) -> new TimedPower(
                    row.getObject("captured_at", OffsetDateTime.class).toInstant(),
                    PostgresTelemetryRepository.readPower(row)), deviceId,
                    session.startedAt().minus(EnergyCalculator.MAX_GAP).atOffset(ZoneOffset.UTC),
                    session.endedAt().plus(EnergyCalculator.MAX_GAP).atOffset(ZoneOffset.UTC));
    }

    private ActivitySession readSession(ResultSet row, int index) throws SQLException {
        OffsetDateTime end = row.getObject("ended_at", OffsetDateTime.class);
        return new ActivitySession(row.getObject("id", UUID.class), row.getString("label"),
                row.getObject("started_at", OffsetDateTime.class).toInstant(), end == null ? null : end.toInstant());
    }
}
