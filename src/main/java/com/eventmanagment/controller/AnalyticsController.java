package com.eventmanagment.controller;

import com.eventmanagment.dao.AuditLogDao;
import com.eventmanagment.dao.EventAnalyticsDao;
import com.eventmanagment.dto.AuditLogRecord;
import com.eventmanagment.dto.EventAnalyticsReport;
import com.eventmanagment.dto.JdbcHealthStatus;
import com.eventmanagment.entity.User;
import com.eventmanagment.model.UserRole;
import com.eventmanagment.service.AuthenticatedUserProvider;
import com.eventmanagment.web.AppLifecycleListener;
import jakarta.servlet.ServletContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Exposes direct JDBC analytics, explicit JDBC organizer reassignment, audit trail queries,
 * and system health diagnostics backed by {@link EventAnalyticsDao} and {@link ServletContext}.
 */
@RestController
@RequestMapping("/api")
public class AnalyticsController {

    private static final Logger log = LoggerFactory.getLogger(AnalyticsController.class);

    private final JdbcTemplate jdbcTemplate;
    private final EventAnalyticsDao eventAnalyticsDao;
    private final AuditLogDao auditLogDao;
    private final AuthenticatedUserProvider authenticatedUserProvider;
    private final ServletContext servletContext;

    public AnalyticsController(
            JdbcTemplate jdbcTemplate,
            EventAnalyticsDao eventAnalyticsDao,
            AuditLogDao auditLogDao,
            AuthenticatedUserProvider authenticatedUserProvider,
            ServletContext servletContext) {
        this.jdbcTemplate = jdbcTemplate;
        this.eventAnalyticsDao = eventAnalyticsDao;
        this.auditLogDao = auditLogDao;
        this.authenticatedUserProvider = authenticatedUserProvider;
        this.servletContext = servletContext;
    }

    @GetMapping("/analytics/summary")
    @PreAuthorize("hasAnyRole('ADMIN', 'ORGANIZER')")
    public ResponseEntity<EventAnalyticsReport> getAnalyticsSummary() {
        User currentUser = authenticatedUserProvider.getAuthenticatedUser();
        UserRole role = UserRole.fromString(currentUser.getRole());
        Long organizerScope = role == UserRole.ADMIN ? null : currentUser.getId();
        return ResponseEntity.ok(eventAnalyticsDao.generateAnalyticsReport(organizerScope));
    }

    @PutMapping("/analytics/events/{eventId}/organizer")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> reassignOrganizer(
            @PathVariable long eventId,
            @RequestBody Map<String, Long> body) {

        Long newOrganizerId = body.get("organizerId");
        if (newOrganizerId == null || newOrganizerId < 1) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Valid organizerId is required"));
        }

        User actor = authenticatedUserProvider.getAuthenticatedUser();
        eventAnalyticsDao.reassignEventOrganizerJdbc(eventId, newOrganizerId);
        auditLogDao.record(
                actor.getEmail(),
                "EVENT_ORGANIZER_REASSIGNED",
                "EVENT",
                eventId,
                "Reassigned organizer to user #" + newOrganizerId + " via JDBC transaction"
        );

        return ResponseEntity.ok(Map.of(
                "message", "Event organizer reassigned via JDBC transaction",
                "eventId", eventId,
                "organizerId", newOrganizerId
        ));
    }

    @GetMapping("/analytics/audit-logs")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<AuditLogRecord>> getAuditLogs(
            @RequestParam(defaultValue = "25") int limit) {
        return ResponseEntity.ok(auditLogDao.findRecentLogs(limit));
    }

    /**
     * Minimal public health check for load balancers and container health checks.
     * Database metadata, table names, counts, and runtime metrics are not exposed here.
     */
    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> getSystemHealth() {
        try {
            Integer result = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            if (Integer.valueOf(1).equals(result)) {
                return ResponseEntity.ok(Map.of("status", "UP"));
            }
        } catch (DataAccessException ex) {
            log.warn("Public health check failed: database unavailable ({})", ex.getClass().getSimpleName());
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("status", "DOWN"));
    }

    /** Detailed operational diagnostics are restricted to administrators. */
    @GetMapping("/analytics/health/details")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> getDetailedSystemHealth() {
        JdbcHealthStatus dbHealth = eventAnalyticsDao.getDatabaseDiagnostics();

        Object startTime = servletContext.getAttribute(AppLifecycleListener.ATTR_START_TIME);
        Object activeSessions = servletContext.getAttribute(AppLifecycleListener.ATTR_ACTIVE_SESSIONS);
        Object totalRequests = servletContext.getAttribute(AppLifecycleListener.ATTR_TOTAL_REQUESTS);

        Map<String, Object> runtime = new LinkedHashMap<>();
        runtime.put("startedAt", startTime instanceof Instant instant ? instant.toString() : null);
        runtime.put("activeSessions", activeSessions instanceof AtomicInteger ai ? ai.get() : 0);
        runtime.put("totalTrackedRequests", totalRequests instanceof AtomicLong al ? al.get() : 0L);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", dbHealth.databaseReachable() ? "UP" : "DEGRADED");
        response.put("database", dbHealth);
        response.put("servletRuntime", runtime);

        HttpStatus httpStatus = dbHealth.databaseReachable()
                ? HttpStatus.OK
                : HttpStatus.SERVICE_UNAVAILABLE;
        return ResponseEntity.status(httpStatus).body(response);
    }
}
