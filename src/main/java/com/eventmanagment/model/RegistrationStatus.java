package com.eventmanagment.model;

import java.util.Arrays;
import java.util.Locale;

/**
 * Lifecycle states of an event registration.
 */
public enum RegistrationStatus {
    CONFIRMED,
    CANCELLED;

    public boolean isConfirmed() {
        return this == CONFIRMED;
    }

    public boolean isCancelled() {
        return this == CANCELLED;
    }

    /**
     * Parses a registration status string safely.
     *
     * @param rawStatus status text
     * @return matching {@link RegistrationStatus}
     */
    public static RegistrationStatus fromString(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank()) {
            throw new IllegalArgumentException("Registration status is required");
        }
        String normalized = rawStatus.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(status -> status.name().equals(normalized))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Invalid registration status: " + rawStatus));
    }
}
