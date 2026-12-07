package edu.unal.ingesoft.monitor.application;

import edu.unal.ingesoft.monitor.domain.TelemetrySample;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TelemetryService {
    private final TelemetryRepository repository;

    public TelemetryService(TelemetryRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public int ingest(String deviceId, List<TelemetrySample> samples) {
        requireDevice(deviceId);
        if (samples == null || samples.isEmpty() || samples.size() > 100
                || samples.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Send a batch of 1 to 100 non-null samples.");
        }
        int inserted = 0;
        // Concurrent batches acquire overlapping sample keys in the same order.
        for (TelemetrySample sample : samples.stream().sorted(Comparator.comparing(TelemetrySample::sampleId)).toList()) {
            if (repository.insert(deviceId, sample)) {
                inserted++;
            }
        }
        return inserted;
    }

    public List<TelemetrySample> latest(String deviceId, int limit) {
        requireDevice(deviceId);
        if (limit < 1 || limit > 600) {
            throw new IllegalArgumentException("Limit must be between 1 and 600.");
        }
        return repository.latest(deviceId, limit);
    }

    private void requireDevice(String deviceId) {
        if (!repository.deviceExists(deviceId)) {
            throw new DeviceNotFound();
        }
    }

    public static class DeviceNotFound extends RuntimeException {}
    public static class SampleConflict extends RuntimeException {}
}
