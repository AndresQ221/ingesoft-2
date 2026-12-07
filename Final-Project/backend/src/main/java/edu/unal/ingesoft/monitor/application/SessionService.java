package edu.unal.ingesoft.monitor.application;

import edu.unal.ingesoft.monitor.application.SessionRepository.Metrics;
import edu.unal.ingesoft.monitor.application.SessionRepository.SessionStats;
import edu.unal.ingesoft.monitor.domain.ActivitySession;
import edu.unal.ingesoft.monitor.domain.EnergyCalculator;
import edu.unal.ingesoft.monitor.domain.TelemetrySample;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SessionService {
    private final SessionRepository sessions;
    private final TelemetryRepository devices;
    private final EnergyCalculator energyCalculator = new EnergyCalculator();

    public SessionService(SessionRepository sessions, TelemetryRepository devices) {
        this.sessions = sessions;
        this.devices = devices;
    }

    public ActivitySession start(String deviceId, String label) {
        requireDevice(deviceId);
        return sessions.start(deviceId, ActivitySession.validatedLabel(label))
                .orElseThrow(() -> new SessionConflict("Close the active session before starting another."));
    }

    public ActivitySession close(String deviceId, UUID id) {
        return sessions.close(deviceId, id).orElseThrow(MissingResource::new);
    }

    public List<ActivitySession> list(String deviceId) {
        requireDevice(deviceId);
        return sessions.list(deviceId);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Timeline timeline(String deviceId, UUID id) {
        ActivitySession session = sessions.find(deviceId, id).orElseThrow(MissingResource::new);
        Instant end = session.endedAt() == null ? Instant.now() : session.endedAt();
        long durationMs = Math.max(0, Duration.between(session.startedAt(), end).toMillis());
        return new Timeline(session, durationMs, devices.between(deviceId, session.startedAt(), end));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Comparison compare(String deviceId, UUID baselineId, UUID candidateId) {
        if (baselineId.equals(candidateId)) {
            throw new IllegalArgumentException("Choose two different sessions.");
        }
        SessionStats baseline = closedSession(deviceId, baselineId);
        SessionStats candidate = closedSession(deviceId, candidateId);
        Metrics difference = baseline.sampleCount() == 0 || candidate.sampleCount() == 0
                ? null : candidate.metrics().differenceFrom(baseline.metrics());
        EnergyCalculator.Result baselineEnergy = energyCalculator.calculate(
                baseline.session(), sessions.powerReadings(deviceId, baseline.session()));
        EnergyCalculator.Result candidateEnergy = energyCalculator.calculate(
                candidate.session(), sessions.powerReadings(deviceId, candidate.session()));
        return new Comparison(baseline, candidate, difference,
                new EnergyComparison(baselineEnergy, candidateEnergy, candidateEnergy.differenceFrom(baselineEnergy)));
    }

    private SessionStats closedSession(String deviceId, UUID id) {
        SessionStats result = sessions.stats(deviceId, id).orElseThrow(MissingResource::new);
        if (result.session().endedAt() == null) {
            throw new SessionConflict("Close both sessions before comparing them.");
        }
        return result;
    }

    private void requireDevice(String deviceId) {
        if (!devices.deviceExists(deviceId)) {
            throw new MissingResource();
        }
    }

    public record Comparison(SessionStats baseline, SessionStats candidate, Metrics difference, EnergyComparison energy) {}
    public record Timeline(ActivitySession session, long durationMs, List<TelemetrySample> samples) {}
    public record EnergyComparison(EnergyCalculator.Result baseline, EnergyCalculator.Result candidate, Double differenceWh) {}
    public static class MissingResource extends RuntimeException {}
    public static class SessionConflict extends RuntimeException {
        public SessionConflict(String message) {
            super(message);
        }
    }
}
