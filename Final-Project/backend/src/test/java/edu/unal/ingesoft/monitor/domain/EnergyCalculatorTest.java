package edu.unal.ingesoft.monitor.domain;

import edu.unal.ingesoft.monitor.domain.EnergyCalculator.TimedPower;
import edu.unal.ingesoft.monitor.domain.PowerReading.Scope;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EnergyCalculatorTest {
    private final EnergyCalculator calculator = new EnergyCalculator();
    private final Instant start = Instant.parse("2026-12-07T12:00:00Z");

    @Test
    void interpolatesAtBothSessionBoundaries() {
        var result = calculator.calculate(session(10), List.of(reading(-5, 60), reading(15, 180)));
        assertEquals(120.0 * 10 / 3600, result.wattHours(), 1e-9);
        assertEquals(1.0, result.coverage());
        assertEquals(Scope.GPU, result.scope());
    }

    @Test
    void excludesLongGapsAndUnavailableReadingsFromCoverage() {
        var result = calculator.calculate(session(75), List.of(
                reading(0, 100), reading(10, 100), reading(41, 100),
                new TimedPower(start.plusSeconds(50), null), reading(60, 100), reading(70, 100)));
        assertEquals(100.0 * 20 / 3600, result.wattHours(), 1e-9);
        assertEquals(20.0 / 75, result.coverage(), 1e-9);
    }

    @Test
    void reportsUnavailableWithoutTwoUsableReadings() {
        var result = calculator.calculate(session(10), List.of(reading(0, 100)));
        assertNull(result.wattHours());
        assertEquals(0.0, result.coverage());
    }

    @Test
    void doesNotMixSourcesOrCompareDifferentScopes() {
        var boardStart = new TimedPower(start.plusSeconds(20), new PowerReading(130.0, "board", Scope.GPU_BOARD));
        var boardEnd = new TimedPower(start.plusSeconds(30), new PowerReading(130.0, "board", Scope.GPU_BOARD));
        var mixed = calculator.calculate(session(30), List.of(reading(0, 100), reading(10, 100), boardStart, boardEnd));
        assertNull(mixed.wattHours());
        assertEquals("MIXED_SOURCES", mixed.unavailableReason());
        var gpu = calculator.calculate(session(30), List.of(reading(0, 100), reading(10, 100)));
        var board = calculator.calculate(session(30), List.of(boardStart, boardEnd));
        assertNull(board.differenceFrom(gpu));
        assertEquals(0.0, gpu.differenceFrom(gpu));
    }

    private ActivitySession session(long seconds) {
        return new ActivitySession(UUID.randomUUID(), "Test", start, start.plusSeconds(seconds));
    }

    private TimedPower reading(long second, double watts) {
        return new TimedPower(start.plusSeconds(second), new PowerReading(watts, "gpu", Scope.GPU));
    }
}
