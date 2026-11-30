package com.eventmanagment.dao;

import com.eventmanagment.dto.EventAnalyticsReport;
import com.eventmanagment.dto.EventDTO;
import com.eventmanagment.dto.EventOccupancyMetric;
import com.eventmanagment.dto.JdbcHealthStatus;
import com.eventmanagment.dto.PageResponse;
import com.eventmanagment.exception.BusinessRuleException;
import com.eventmanagment.exception.ResourceNotFoundException;
import com.eventmanagment.model.UserRole;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Direct JDBC implementation demonstrating Connection pooling via {@link DataSource},
 * parameterized {@link PreparedStatement} queries, {@link ResultSet} mapping,
 * {@link DatabaseMetaData} inspection, and explicit JDBC transaction management.
 */
@Repository
public class JdbcEventAnalyticsDao implements EventAnalyticsDao {

    private static final Logger log = LoggerFactory.getLogger(JdbcEventAnalyticsDao.class);

    private final DataSource dataSource;

    public JdbcEventAnalyticsDao(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public List<EventOccupancyMetric> getEventOccupancyMetrics(Long organizerId) {
        String baseSql = """
                SELECT
                    e.id AS event_id,
                    e.title,
                    e.location,
                    e.event_date,
                    e.capacity,
                    e.available_seats,
                    COALESCE(u.name, 'Unassigned') AS organizer_name,
                    COALESCE(SUM(CASE WHEN r.status = 'CONFIRMED' THEN 1 ELSE 0 END), 0) AS confirmed_count,
                    COALESCE(SUM(CASE WHEN r.status = 'CANCELLED' THEN 1 ELSE 0 END), 0) AS cancelled_count
                FROM events e
                LEFT JOIN users u ON u.id = e.organizer_id
                LEFT JOIN registrations r ON r.event_id = e.id
                %s
                GROUP BY e.id, e.title, e.location, e.event_date, e.capacity, e.available_seats, u.name
                ORDER BY e.event_date ASC, e.id DESC
                """;

        String whereClause = organizerId != null ? "WHERE e.organizer_id = ?" : "";
        String sql = baseSql.formatted(whereClause);
        List<EventOccupancyMetric> metrics = new ArrayList<>();

        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {

            if (organizerId != null) {
                ps.setLong(1, organizerId);
            }

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int capacity = rs.getInt("capacity");
                    int availableSeats = rs.getInt("available_seats");
                    int confirmed = rs.getInt("confirmed_count");
                    int cancelled = rs.getInt("cancelled_count");
                    int booked = Math.max(0, capacity - availableSeats);
                    double occupancyPct = capacity > 0
                            ? Math.round((booked * 10000.0) / capacity) / 100.0
                            : 0.0;

                    Timestamp ts = rs.getTimestamp("event_date");
                    LocalDateTime eventDate = ts != null ? ts.toLocalDateTime() : null;

                    metrics.add(new EventOccupancyMetric(
                            rs.getLong("event_id"),
                            rs.getString("title"),
                            rs.getString("location"),
                            eventDate,
                            capacity,
                            availableSeats,
                            confirmed,
                            cancelled,
                            occupancyPct,
                            rs.getString("organizer_name")
                    ));
                }
            }
        } catch (SQLException ex) {
            log.error("JDBC error fetching event occupancy metrics (SQLState={})", ex.getSQLState(), ex);
            throw new IllegalStateException("Failed to load event occupancy metrics via JDBC", ex);
        }

        return metrics;
    }

    @Override
    public Map<String, Long> getUserCountsByRole() {
        String sql = """
                SELECT role, COUNT(*) AS total
                FROM users
                GROUP BY role
                ORDER BY role ASC
                """;

        Map<String, Long> counts = new LinkedHashMap<>();

        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                counts.put(rs.getString("role"), rs.getLong("total"));
            }
        } catch (SQLException ex) {
            log.error("JDBC error fetching user role counts (SQLState={})", ex.getSQLState(), ex);
            throw new IllegalStateException("Failed to aggregate user role counts via JDBC", ex);
        }

        return counts;
    }

    @Override
    public EventAnalyticsReport generateAnalyticsReport(Long organizerId) {
        List<EventOccupancyMetric> metrics = getEventOccupancyMetrics(organizerId);
        Map<String, Long> usersByRole = organizerId == null ? getUserCountsByRole() : Map.of();

        int totalCapacity = metrics.stream().mapToInt(EventOccupancyMetric::capacity).sum();
        int totalConfirmed = metrics.stream().mapToInt(EventOccupancyMetric::confirmedRegistrations).sum();
        int totalCancelled = metrics.stream().mapToInt(EventOccupancyMetric::cancelledRegistrations).sum();
        int totalOccupied = metrics.stream()
                .mapToInt(metric -> Math.max(0, metric.capacity() - metric.availableSeats()))
                .sum();

        double overallRate = totalCapacity > 0
                ? Math.round((totalOccupied * 10000.0) / totalCapacity) / 100.0
                : 0.0;

        return new EventAnalyticsReport(
                Instant.now(),
                metrics.size(),
                totalCapacity,
                totalConfirmed,
                totalCancelled,
                overallRate,
                usersByRole,
                metrics
        );
    }

    @Override
    public PageResponse<EventDTO> searchEventsJdbc(
            String query,
            String location,
            boolean onlyAvailable,
            int page,
            int size) {

        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 50);
        int offset = safePage * safeSize;

        StringBuilder whereClause = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();

        if (query != null && !query.isBlank()) {
            String likePattern = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
            whereClause.append(" AND (LOWER(title) LIKE ? OR LOWER(description) LIKE ? OR LOWER(location) LIKE ?)");
            params.add(likePattern);
            params.add(likePattern);
            params.add(likePattern);
        }

        if (location != null && !location.isBlank()) {
            whereClause.append(" AND LOWER(location) LIKE ?");
            params.add("%" + location.trim().toLowerCase(Locale.ROOT) + "%");
        }

        if (onlyAvailable) {
            whereClause.append(" AND available_seats > 0");
        }

        String countSql = "SELECT COUNT(*) FROM events" + whereClause;
        String selectSql = """
                SELECT id, title, description, location, event_date, capacity, available_seats, organizer_id
                FROM events
                """ + whereClause + " ORDER BY event_date ASC, id DESC LIMIT ? OFFSET ?";

        try (Connection connection = dataSource.getConnection()) {
            long totalElements = executeCountQuery(connection, countSql, params);

            List<EventDTO> items = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement(selectSql)) {
                int idx = bindParameters(ps, params);
                ps.setInt(idx++, safeSize);
                ps.setInt(idx, offset);

                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Timestamp ts = rs.getTimestamp("event_date");
                        LocalDateTime eventDate = ts != null ? ts.toLocalDateTime() : null;
                        long orgId = rs.getLong("organizer_id");
                        Long organizerId = rs.wasNull() ? null : orgId;

                        items.add(new EventDTO(
                                rs.getLong("id"),
                                rs.getString("title"),
                                rs.getString("description"),
                                rs.getString("location"),
                                eventDate,
                                rs.getInt("capacity"),
                                rs.getInt("available_seats"),
                                organizerId
                        ));
                    }
                }
            }

            return PageResponse.of(items, safePage, safeSize, totalElements);
        } catch (SQLException ex) {
            log.error("JDBC error searching events (SQLState={})", ex.getSQLState(), ex);
            throw new IllegalStateException("Failed to search events via JDBC", ex);
        }
    }

    @Override
    public JdbcHealthStatus getDatabaseDiagnostics() {
        try (Connection connection = dataSource.getConnection()) {
            boolean valid = connection.isValid(2);
            DatabaseMetaData metaData = connection.getMetaData();
            String catalog = connection.getCatalog();

            List<String> tables = new ArrayList<>();
            try (ResultSet tablesRs = metaData.getTables(catalog, null, "%", new String[]{"TABLE"})) {
                ResultSetMetaData rsMeta = tablesRs.getMetaData();
                boolean hasTableNameColumn = hasColumn(rsMeta, "TABLE_NAME");
                while (tablesRs.next() && hasTableNameColumn) {
                    tables.add(tablesRs.getString("TABLE_NAME"));
                }
            }

            long events = executeSimpleCount(connection, "SELECT COUNT(*) FROM events");
            long users = executeSimpleCount(connection, "SELECT COUNT(*) FROM users");
            long registrations = executeSimpleCount(connection, "SELECT COUNT(*) FROM registrations");

            return new JdbcHealthStatus(
                    valid,
                    metaData.getDatabaseProductName(),
                    metaData.getDatabaseProductVersion(),
                    metaData.getDriverName(),
                    catalog,
                    tables,
                    events,
                    users,
                    registrations
            );
        } catch (SQLException ex) {
            log.error("JDBC diagnostics check failed (SQLState={})", ex.getSQLState(), ex);
            return new JdbcHealthStatus(false, "Unavailable", "N/A", "N/A", "N/A", List.of(), 0, 0, 0);
        }
    }

    /**
     * Reassigns an event's organizer inside an explicit JDBC transaction using
     * {@code setAutoCommit(false)}, a {@link Savepoint}, and {@code commit()}/{@code rollback()}.
     */
    @Override
    public void reassignEventOrganizerJdbc(long eventId, long newOrganizerId) {
        String lockEventSql = "SELECT id FROM events WHERE id = ? FOR UPDATE";
        String findUserSql = "SELECT id, role FROM users WHERE id = ?";
        String updateSql = "UPDATE events SET organizer_id = ? WHERE id = ?";

        Connection connection = null;
        boolean previousAutoCommit = true;
        Savepoint beforeUpdate = null;

        try {
            connection = dataSource.getConnection();
            previousAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);

            try (PreparedStatement lockStmt = connection.prepareStatement(lockEventSql)) {
                lockStmt.setLong(1, eventId);
                try (ResultSet rs = lockStmt.executeQuery()) {
                    if (!rs.next()) {
                        throw new ResourceNotFoundException("Event not found with id: " + eventId);
                    }
                }
            }

            String targetRole;
            try (PreparedStatement userStmt = connection.prepareStatement(findUserSql)) {
                userStmt.setLong(1, newOrganizerId);
                try (ResultSet rs = userStmt.executeQuery()) {
                    if (!rs.next()) {
                        throw new ResourceNotFoundException("User not found with id: " + newOrganizerId);
                    }
                    targetRole = rs.getString("role");
                }
            }

            UserRole parsedRole = UserRole.fromString(targetRole);
            if (!parsedRole.canManageEvents()) {
                throw new BusinessRuleException(
                        "INVALID_ORGANIZER_ROLE",
                        "Target user must have ADMIN or ORGANIZER role"
                );
            }

            beforeUpdate = connection.setSavepoint("before_organizer_update");

            try (PreparedStatement updateStmt = connection.prepareStatement(updateSql)) {
                updateStmt.setLong(1, newOrganizerId);
                updateStmt.setLong(2, eventId);
                int updatedRows = updateStmt.executeUpdate();
                if (updatedRows != 1) {
                    throw new IllegalStateException("Expected 1 event row updated, got " + updatedRows);
                }
            }

            connection.commit();
            log.info("JDBC transaction committed: event {} reassigned to organizer {}", eventId, newOrganizerId);
        } catch (SQLException ex) {
            rollbackSafely(connection, beforeUpdate);
            log.error("JDBC transaction rolled back (SQLState={})", ex.getSQLState(), ex);
            throw new IllegalStateException("Database error during organizer reassignment", ex);
        } catch (RuntimeException ex) {
            rollbackSafely(connection, null);
            throw ex;
        } finally {
            restoreAndClose(connection, previousAutoCommit);
        }
    }

    private long executeCountQuery(Connection connection, String sql, List<Object> params) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            bindParameters(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        }
    }

    private long executeSimpleCount(Connection connection, String sql) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0L;
        }
    }

    private int bindParameters(PreparedStatement ps, List<Object> params) throws SQLException {
        int idx = 1;
        for (Object param : params) {
            ps.setObject(idx++, param);
        }
        return idx;
    }

    private boolean hasColumn(ResultSetMetaData metaData, String columnName) throws SQLException {
        int count = metaData.getColumnCount();
        for (int i = 1; i <= count; i++) {
            if (columnName.equalsIgnoreCase(metaData.getColumnName(i))) {
                return true;
            }
        }
        return false;
    }

    private void rollbackSafely(Connection connection, Savepoint savepoint) {
        if (connection == null) {
            return;
        }
        try {
            if (savepoint != null) {
                connection.rollback(savepoint);
            } else {
                connection.rollback();
            }
        } catch (SQLException rollbackEx) {
            log.warn("JDBC rollback failed", rollbackEx);
        }
    }

    private void restoreAndClose(Connection connection, boolean previousAutoCommit) {
        if (connection == null) {
            return;
        }
        try {
            connection.setAutoCommit(previousAutoCommit);
        } catch (SQLException ex) {
            log.warn("Failed to restore JDBC autoCommit", ex);
        }
        try {
            connection.close();
        } catch (SQLException ex) {
            log.warn("Failed to close JDBC connection", ex);
        }
    }
}
