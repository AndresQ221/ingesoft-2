package edu.unal.ingesoft.monitor.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

public class EnergyCalculator {
    public static final Duration MAX_GAP = Duration.ofSeconds(30);

    public Result calculate(ActivitySession session, List<TimedPower> readings) {
        double wattSeconds = 0;
        double coveredSeconds = 0;
        PowerReading source = null;
        for (int i = 1; i < readings.size(); i++) {
            TimedPower from = readings.get(i - 1);
            TimedPower to = readings.get(i);
            Duration gap = Duration.between(from.at(), to.at());
            if (gap.isZero() || gap.isNegative() || gap.compareTo(MAX_GAP) > 0
                    || !sameSource(from.power(), to.power())) {
                continue;
            }
            Instant start = from.at().isBefore(session.startedAt()) ? session.startedAt() : from.at();
            Instant end = to.at().isAfter(session.endedAt()) ? session.endedAt() : to.at();
            if (!start.isBefore(end)) {
                continue;
            }
            if (source != null && !sameSource(source, from.power())) {
                return new Result(null, null, null, 0, "MIXED_SOURCES");
            }
            source = from.power();
            double startRatio = Duration.between(from.at(), start).toNanos() / (double) gap.toNanos();
            double endRatio = Duration.between(from.at(), end).toNanos() / (double) gap.toNanos();
            double change = to.power().watts() - from.power().watts();
            double meanWatts = from.power().watts() + change * (startRatio + endRatio) / 2;
            double seconds = Duration.between(start, end).toNanos() / 1e9;
            wattSeconds += seconds * meanWatts;
            coveredSeconds += seconds;
        }
        if (source == null) {
            return new Result(null, null, null, 0, "NO_VALID_INTERVALS");
        }
        Duration duration = Duration.between(session.startedAt(), session.endedAt());
        double totalSeconds = duration.getSeconds() + duration.getNano() / 1e9;
        return new Result(wattSeconds / 3600, source.source(), source.scope(),
                Math.min(1, coveredSeconds / totalSeconds), null);
    }

    private boolean sameSource(PowerReading first, PowerReading second) {
        return first != null && second != null && first.scope() == second.scope()
                && first.source().equals(second.source());
    }

    public record TimedPower(Instant at, PowerReading power) {}

    public record Result(Double wattHours, String source, PowerReading.Scope scope,
                         double coverage, String unavailableReason) {
        public Double differenceFrom(Result baseline) {
            return wattHours != null && baseline.wattHours != null && scope == baseline.scope
                    && source.equals(baseline.source) ? wattHours - baseline.wattHours : null;
        }
    }
}
