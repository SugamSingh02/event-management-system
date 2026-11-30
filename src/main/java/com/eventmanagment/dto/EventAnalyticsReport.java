package com.eventmanagment.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Aggregated analytics snapshot computed via direct JDBC and Java Streams.
 */
public record EventAnalyticsReport(
        Instant generatedAt,
        int totalEvents,
        int totalCapacity,
        int totalConfirmedRegistrations,
        int totalCancelledRegistrations,
        double overallOccupancyRate,
        Map<String, Long> usersByRole,
        List<EventOccupancyMetric> eventMetrics
) {
    public EventAnalyticsReport {
        usersByRole = usersByRole == null ? Map.of() : Map.copyOf(usersByRole);
        eventMetrics = eventMetrics == null ? List.of() : List.copyOf(eventMetrics);
    }
}
