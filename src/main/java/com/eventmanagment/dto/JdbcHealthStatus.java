package com.eventmanagment.dto;

import java.util.List;

/**
 * Database connectivity and JDBC metadata snapshot for health checks and diagnostics.
 */
public record JdbcHealthStatus(
        boolean databaseReachable,
        String databaseProductName,
        String databaseProductVersion,
        String driverName,
        String catalog,
        List<String> detectedTables,
        long eventCount,
        long userCount,
        long registrationCount
) {
    public JdbcHealthStatus {
        detectedTables = detectedTables == null ? List.of() : List.copyOf(detectedTables);
    }
}
