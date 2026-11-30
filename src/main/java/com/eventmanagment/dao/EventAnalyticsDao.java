package com.eventmanagment.dao;

import com.eventmanagment.dto.EventAnalyticsReport;
import com.eventmanagment.dto.EventDTO;
import com.eventmanagment.dto.EventOccupancyMetric;
import com.eventmanagment.dto.JdbcHealthStatus;
import com.eventmanagment.dto.PageResponse;

import java.util.List;
import java.util.Map;

/**
 * Direct JDBC data access contract for analytics, paginated search, diagnostics,
 * and explicit JDBC transaction workflows.
 */
public interface EventAnalyticsDao {

    List<EventOccupancyMetric> getEventOccupancyMetrics(Long organizerId);

    Map<String, Long> getUserCountsByRole();

    EventAnalyticsReport generateAnalyticsReport(Long organizerId);

    PageResponse<EventDTO> searchEventsJdbc(
            String query,
            String location,
            boolean onlyAvailable,
            int page,
            int size
    );

    JdbcHealthStatus getDatabaseDiagnostics();

    void reassignEventOrganizerJdbc(long eventId, long newOrganizerId);
}
