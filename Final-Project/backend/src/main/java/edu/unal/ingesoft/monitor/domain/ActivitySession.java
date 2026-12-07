package edu.unal.ingesoft.monitor.domain;

import java.time.Instant;
import java.util.UUID;

public record ActivitySession(UUID id, String label, Instant startedAt, Instant endedAt) {
    public static String validatedLabel(String label) {
        if (label == null || label.isBlank() || label.strip().length() > 80) {
            throw new IllegalArgumentException("Enter a session name of 1 to 80 characters.");
        }
        return label.strip();
    }
}
