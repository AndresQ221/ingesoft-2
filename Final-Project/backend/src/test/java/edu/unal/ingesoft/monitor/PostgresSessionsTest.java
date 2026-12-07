package edu.unal.ingesoft.monitor;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "MONITOR_TEST_DB_URL", matches = ".+")
class PostgresSessionsTest {
    private static final String DEVICE = "synthetic-test-pc";
    private static final String DEMO = "demo-pc";
    private static final String TOKEN = "synthetic-collector-token";
    private static final Instant START = Instant.parse("2025-02-01T15:00:00Z");
    private static final UUID FIRST = UUID.fromString("50000000-0000-4000-8000-000000000001");
    private static final UUID SECOND = UUID.fromString("50000000-0000-4000-8000-000000000002");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static ConfigurableApplicationContext context;
    private static String base;

    @BeforeAll
    static void startBackendAndSubmitSamples() throws Exception {
        context = new SpringApplicationBuilder(MonitorApplication.class).run(
                "--server.port=0", "--server.address=127.0.0.1",
                "--spring.datasource.url=" + System.getenv("MONITOR_TEST_DB_URL"),
                "--spring.datasource.username=" + System.getenv("MONITOR_TEST_DB_USER"),
                "--spring.datasource.password=" + System.getenv("MONITOR_TEST_DB_PASSWORD"),
                "--monitor.ingest-token=" + TOKEN);
        base = "http://127.0.0.1:" + context.getEnvironment().getRequiredProperty("local.server.port")
                + "/api/v1/devices/";
        JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
        jdbc.update("INSERT INTO device (id, name) VALUES (?, ?)", DEVICE, "Synthetic integration PC");
        insertSession(jdbc, FIRST, "Synthetic baseline", 0, 30);
        insertSession(jdbc, SECOND, "Synthetic candidate", 30, 60);

        var batch = List.of(sample(-1, 100, 100, 100, 120, 120),
                sample(0, 10, 40, 20, 44, 42),
                sample(10, 20, 50, 40, null, 48),
                sample(29, 30, 60, 60, 56, 51),
                sample(30, 50, 70, 70, 65, null),
                sample(40, 70, 80, 90, 75, 79),
                sample(59, 90, 90, 95, 85, 87),
                sample(60, 100, 100, 100, 120, 120));
        assertEquals(8, check("POST", DEVICE + "/samples", batch, 200).path("inserted").asInt());
    }

    @AfterAll
    static void closeBackend() {
        if (context != null) context.close();
    }

    @Test
    void timelineUsesInclusiveStartAndExclusiveEnd() throws Exception {
        var first = check("GET", timeline(DEVICE, FIRST), null, 200);
        var second = check("GET", timeline(DEVICE, SECOND), null, 200);
        assertEquals(30_000, first.path("durationMs").asLong());
        assertEquals(30_000, second.path("durationMs").asLong());
        assertTimes(first, 0, 10, 29);
        assertTimes(second, 30, 40, 59);
    }

    @Test
    void comparisonCalculatesAveragesAndPeaksWithoutCountingMissingSensors() throws Exception {
        JsonNode result = check("GET", DEVICE + "/sessions/comparison?baselineId=" + FIRST + "&candidateId=" + SECOND, null, 200);
        JsonNode baseline = result.path("baseline");
        JsonNode candidate = result.path("candidate");
        assertEquals(3, baseline.path("sampleCount").asInt());
        assertEquals(3, candidate.path("sampleCount").asInt());
        assertEquals(2, baseline.path("cpuTempSampleCount").asInt());
        assertEquals(2, candidate.path("gpuTempSampleCount").asInt());
        assertMetrics(baseline.path("metrics"), 20, 30, 50, 60, 40, 60, 50, 56, 47, 51);
        assertMetrics(candidate.path("metrics"), 70, 90, 80, 90, 85, 95, 75, 85, 83, 87);
        assertMetrics(result.path("difference"), 50, 60, 30, 30, 45, 35, 25, 29, 36, 36);
    }

    @Test
    void demoHasOnlySyntheticReadingsAndBlocksCrossDeviceAccessAndWrites() throws Exception {
        JsonNode demoSessions = check("GET", DEMO + "/sessions", null, 200);
        assertEquals(2, demoSessions.size());
        UUID juego = UUID.fromString(demoSessions.get(0).path("id").asText());
        UUID reposo = UUID.fromString(demoSessions.get(1).path("id").asText());
        assertEquals("Juego", demoSessions.get(0).path("label").asText());
        assertEquals("Reposo", demoSessions.get(1).path("label").asText());

        JsonNode readings = check("GET", DEMO + "/samples", null, 200);
        assertEquals(50, readings.size());
        for (JsonNode reading : readings) {
            assertEquals("Synthetic GPU power source", reading.path("power").path("source").asText());
        }
        var result = check("GET", DEMO + "/sessions/comparison?baselineId=" + reposo + "&candidateId=" + juego, null, 200);
        assertEquals(3, result.path("energy").path("baseline").path("wattHours").asDouble(), 1e-9);
        assertEquals(11, result.path("energy").path("candidate").path("wattHours").asDouble(), 1e-9);
        check("GET", timeline(DEMO, FIRST), null, 404);
        check("GET", timeline(DEVICE, reposo), null, 404);
        check("POST", DEMO + "/samples", List.of(sample(1, 1, 1, 1, 30, 30)), 403);
        check("POST", DEMO + "/sessions", Map.of("label", "Attempted write"), 403);
        check("PATCH", DEMO + "/sessions/" + reposo + "/close", null, 403);
        assertEquals(readings, check("GET", DEMO + "/samples", null, 200));
        assertEquals(demoSessions, check("GET", DEMO + "/sessions", null, 200));
    }

    private static void insertSession(JdbcTemplate jdbc, UUID id, String label, int from, int to) {
        jdbc.update("INSERT INTO activity_session (id, device_id, label, started_at, ended_at) VALUES (?, ?, ?, ?, ?)",
                id, DEVICE, label, START.plusSeconds(from).atOffset(ZoneOffset.UTC),
                START.plusSeconds(to).atOffset(ZoneOffset.UTC));
    }

    private static Map<String, Object> sample(int seconds, int cpu, int ram, int gpu, Integer cpuTemp, Integer gpuTemp) {
        Map<String, Object> sample = new HashMap<>(Map.of("sampleId", UUID.randomUUID().toString(),
                "capturedAt", START.plusSeconds(seconds).toString(), "cpuPct", cpu, "ramPct", ram, "gpuPct", gpu));
        if (cpuTemp != null) sample.put("cpuTempC", cpuTemp);
        if (gpuTemp != null) sample.put("gpuTempC", gpuTemp);
        return sample;
    }

    private static String timeline(String device, UUID id) {
        return device + "/sessions/" + id + "/timeline";
    }

    private static void assertTimes(JsonNode timeline, int... offsets) {
        JsonNode samples = timeline.path("samples");
        assertEquals(offsets.length, samples.size());
        for (int i = 0; i < offsets.length; i++) {
            assertEquals(START.plusSeconds(offsets[i]), Instant.parse(samples.get(i).path("capturedAt").asText()));
        }
    }

    private static void assertMetrics(JsonNode metrics, double... values) {
        List<String> keys = List.of("avgCpu", "peakCpu", "avgRam", "peakRam", "avgGpu", "peakGpu",
                "avgCpuTemp", "peakCpuTemp", "avgGpuTemp", "peakGpuTemp");
        for (int i = 0; i < keys.size(); i++) {
            JsonNode metric = metrics.path(keys.get(i));
            assertTrue(metric.isNumber(), keys.get(i));
            assertEquals(values[i], metric.asDouble(), 1e-9, keys.get(i));
        }
    }

    private static JsonNode check(String method, String path, Object payload, int status) throws Exception {
        var body = payload == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(payload));
        HttpRequest request = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json").header("Authorization", "Bearer " + TOKEN)
                .method(method, body).build();
        var response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), method + " " + path + " " + response.body());
        return JSON.readTree(response.body());
    }
}
