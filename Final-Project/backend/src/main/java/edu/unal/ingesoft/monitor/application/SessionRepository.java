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
    Optional<ActivitySession> find(String deviceId, UUID id);
    Optional<SessionStats> stats(String deviceId, UUID id);
    List<TimedPower> powerReadings(String deviceId, ActivitySession session);

    record Metrics(Double avgCpu, Double peakCpu, Double avgRam, Double peakRam, Double avgGpu, Double peakGpu,
                   Double avgCpuTemp, Double peakCpuTemp, Double avgGpuTemp, Double peakGpuTemp) {
        Metrics differenceFrom(Metrics baseline) {
            return new Metrics(avgCpu - baseline.avgCpu, peakCpu - baseline.peakCpu,
                    avgRam - baseline.avgRam, peakRam - baseline.peakRam,
                    delta(avgGpu, baseline.avgGpu), delta(peakGpu, baseline.peakGpu),
                    delta(avgCpuTemp, baseline.avgCpuTemp), delta(peakCpuTemp, baseline.peakCpuTemp),
                    delta(avgGpuTemp, baseline.avgGpuTemp), delta(peakGpuTemp, baseline.peakGpuTemp));
        }

        private static Double delta(Double candidate, Double baseline) {
            return candidate == null || baseline == null ? null : candidate - baseline;
        }
    }

    record SessionStats(ActivitySession session, long sampleCount, Metrics metrics, long gpuSampleCount,
                        long cpuTempSampleCount, long gpuTempSampleCount) {}
}
