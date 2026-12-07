package edu.unal.ingesoft.monitor.domain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

public record TelemetrySample(UUID sampleId, Instant capturedAt, Double cpuPct, Double ramPct, PowerReading power) {
    public TelemetrySample {
        if (sampleId == null || capturedAt == null) {
            throw new IllegalArgumentException("Sample ID and capture time are required.");
        }
        capturedAt = capturedAt.truncatedTo(ChronoUnit.MICROS);
        validatePercentage(cpuPct);
        validatePercentage(ramPct);
        cpuPct = cpuPct == 0 ? 0.0 : cpuPct;
        ramPct = ramPct == 0 ? 0.0 : ramPct;
    }

    private static void validatePercentage(Double value) {
        if (value == null || !Double.isFinite(value) || value < 0 || value > 100) {
            throw new IllegalArgumentException("CPU and RAM percentages must be between 0 and 100.");
        }
    }
}
