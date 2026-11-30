package com.eventmanagment.dto;

import java.time.LocalDateTime;

/**
 * Immutable audit log entry returned by JDBC queries.
 */
public record AuditLogRecord(
        Long id,
        String actorEmail,
        String action,
        String entityType,
        Long entityId,
        String details,
        LocalDateTime createdAt
) {
}
