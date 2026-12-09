package edu.unal.ingesoft.monitor.infrastructure;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
public class LocalCpuSnapshot {
    private final JsonMapper mapper;

    public LocalCpuSnapshot(JsonMapper mapper) {
        this.mapper = mapper;
    }

    public Optional<Details> latest() {
        String local = System.getenv("LOCALAPPDATA");
        if (local == null || local.isBlank()) {
            return Optional.empty();
        }
        Path file = Path.of(local, "PCResourceMonitor", "cpu-details.json");
        try {
            Details details = mapper.readValue(file.toFile(), Details.class);
            Instant now = Instant.now();
            if (details == null || details.capturedAt() == null || details.capturedAt().isAfter(now)
                    || details.capturedAt().isBefore(now.minusSeconds(30))
                    || details.logicalUsagePct() == null || details.logicalUsagePct().isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(details);
        } catch (JacksonException error) {
            return Optional.empty();
        }
    }

    public record Details(Instant capturedAt, Integer physicalCores, Double frequencyMHz,
                          List<Double> logicalUsagePct, List<List<Integer>> physicalCoreGroups,
                          List<Integer> logicalFrequencyMHz, Double cpuUsagePct, Double cpuTempC,
                          JsonNode ryzen, JsonNode memory, JsonNode gpu, JsonNode storage, JsonNode network) {}
}
