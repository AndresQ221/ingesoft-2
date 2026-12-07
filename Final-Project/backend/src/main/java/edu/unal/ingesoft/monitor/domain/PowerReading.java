package edu.unal.ingesoft.monitor.domain;

public record PowerReading(Double watts, String source, Scope scope) {
    public PowerReading {
        if (watts == null || !Double.isFinite(watts) || watts < 0 || watts > 1_000_000
                || source == null || source.isBlank() || source.length() > 160 || scope == null) {
            throw new IllegalArgumentException("Power requires valid watts, a source, and a scope.");
        }
        watts = watts == 0 ? 0.0 : watts;
        source = source.strip();
    }

    public enum Scope { GPU, GPU_BOARD, WHOLE_PC }
}
