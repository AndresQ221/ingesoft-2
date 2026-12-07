package edu.unal.ingesoft.monitor.application;

import edu.unal.ingesoft.monitor.domain.ActivitySession;
import edu.unal.ingesoft.monitor.domain.EnergyCalculator.TimedPower;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SessionRepository {
    Optional<ActivitySession> start(String deviceId, String label);
    Optional<ActivitySession> close(String deviceId, UUID id);
    List<ActivitySession> list(String deviceId);
    Optional<SessionStats> stats(String deviceId, UUID id);
    List<TimedPower> powerReadings(String deviceId, ActivitySession session);

    record Metrics(Double avgCpu, Double peakCpu, Double avgRam, Double peakRam) {
        Metrics differenceFrom(Metrics baseline) {
            return new Metrics(avgCpu - baseline.avgCpu, peakCpu - baseline.peakCpu,
                    avgRam - baseline.avgRam, peakRam - baseline.peakRam);
        }
    }

    record SessionStats(ActivitySession session, long sampleCount, Metrics metrics) {}
}
