package com.eventmanagment.model;

import java.util.Arrays;
import java.util.Locale;

/**
 * Domain roles supported by the Event Management System.
 */
public enum UserRole {
    ADMIN("Administrator", true, true),
    ORGANIZER("Organizer", true, false),
    ATTENDEE("Attendee", false, false);

    private final String displayName;
    private final boolean canManageEvents;
    private final boolean canManageUsers;

    UserRole(String displayName, boolean canManageEvents, boolean canManageUsers) {
        this.displayName = displayName;
        this.canManageEvents = canManageEvents;
        this.canManageUsers = canManageUsers;
    }

    public String getDisplayName() {
        return displayName;
    }

    public boolean canManageEvents() {
        return canManageEvents;
    }

    public boolean canManageUsers() {
        return canManageUsers;
    }

    public String authority() {
        return "ROLE_" + name();
    }

    /**
     * Parses a role string in a case-insensitive manner.
     *
     * @param rawRole raw role text
     * @return matching {@link UserRole}
     * @throws IllegalArgumentException if null, blank, or unknown
     */
    public static UserRole fromString(String rawRole) {
        if (rawRole == null || rawRole.isBlank()) {
            throw new IllegalArgumentException("User role is required");
        }
        String normalized = rawRole.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(role -> role.name().equals(normalized))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Invalid user role: " + rawRole));
    }
}
