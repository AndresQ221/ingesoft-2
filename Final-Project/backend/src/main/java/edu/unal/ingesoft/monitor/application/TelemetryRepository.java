package edu.unal.ingesoft.monitor.application;

import edu.unal.ingesoft.monitor.domain.TelemetrySample;
import java.util.List;

public interface TelemetryRepository {
    boolean deviceExists(String deviceId);
    boolean insert(String deviceId, TelemetrySample sample);
    List<TelemetrySample> latest(String deviceId, int limit);
}
