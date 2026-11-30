package com.eventmanagment.dto;

import java.time.LocalDateTime;

/**
 * Per-event occupancy metric aggregated directly via JDBC.
 */
public record EventOccupancyMetric(
        Long eventId,
        String title,
        String location,
        LocalDateTime eventDate,
        int capacity,
        int availableSeats,
        int confirmedRegistrations,
        int cancelledRegistrations,
        double occupancyPercentage,
        String organizerName
) {
}
