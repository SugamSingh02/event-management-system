package com.eventmanagment.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Typed login payload supporting either identifier or email fields.
 */
public record LoginRequest(
        String identifier,
        String email,
        @NotBlank(message = "Password is required") String password,
        String role
) {
    /**
     * Resolves the effective login identifier from either {@code identifier} or {@code email}.
     */
    public String resolvedIdentifier() {
        if (identifier != null && !identifier.isBlank()) {
            return identifier.trim();
        }
        return email != null ? email.trim() : "";
    }
}
