package edu.unal.ingesoft.monitor.presentation;

import edu.unal.ingesoft.monitor.application.TelemetryService;
import edu.unal.ingesoft.monitor.domain.TelemetrySample;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/devices/{deviceId}/samples")
public class TelemetryController {
    private final TelemetryService telemetry;
    private final byte[] ingestToken;

    public TelemetryController(TelemetryService telemetry, @Value("${monitor.ingest-token}") String token) {
        this.telemetry = telemetry;
        if (token.isBlank()) {
            throw new IllegalArgumentException("Configure a nonempty MONITOR_INGEST_TOKEN.");
        }
        ingestToken = ("Bearer " + token).getBytes(StandardCharsets.UTF_8);
    }

    @PostMapping
    public IngestResult ingest(@PathVariable String deviceId,
            @RequestHeader(value = "Authorization", defaultValue = "") String authorization,
            @RequestBody List<TelemetrySample> samples) {
        if (!MessageDigest.isEqual(ingestToken, authorization.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Collector credential required.");
        }
        DemoController.requireWritableDevice(deviceId);
        int inserted = telemetry.ingest(deviceId, samples);
        return new IngestResult(inserted, samples.size() - inserted);
    }

    @GetMapping
    public List<TelemetrySample> latest(@PathVariable String deviceId,
            @RequestParam(defaultValue = "120") int limit) {
        return telemetry.latest(deviceId, limit);
    }

    @ExceptionHandler(TelemetryService.DeviceNotFound.class)
    ProblemDetail missingDevice() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Device not found.");
    }

    @ExceptionHandler(TelemetryService.SampleConflict.class)
    ProblemDetail conflictingSample() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Sample ID already has different content.");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail invalidRequest(IllegalArgumentException error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, error.getMessage());
    }

    public record IngestResult(int inserted, int duplicates) {}
}
