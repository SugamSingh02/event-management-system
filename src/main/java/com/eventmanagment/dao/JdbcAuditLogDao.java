package com.eventmanagment.dao;

import com.eventmanagment.dto.AuditLogRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.sql.Types;
import java.util.List;

/**
 * Direct JDBC audit trail DAO. JdbcTemplate uses Spring's transaction-aware
 * connection lookup, so audit inserts join an active transaction when present.
 */
@Repository
public class JdbcAuditLogDao implements AuditLogDao {

    private static final Logger log = LoggerFactory.getLogger(JdbcAuditLogDao.class);

    private static final String INSERT_SQL = """
            INSERT INTO audit_logs (actor_email, action, entity_type, entity_id, details, created_at)
            VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
            """;

    private static final String SELECT_RECENT_SQL = """
            SELECT id, actor_email, action, entity_type, entity_id, details, created_at
            FROM audit_logs
            ORDER BY created_at DESC, id DESC
            LIMIT ?
            """;

    private static final RowMapper<AuditLogRecord> AUDIT_LOG_ROW_MAPPER = (rs, rowNum) -> {
        long rawEntityId = rs.getLong("entity_id");
        Long entityId = rs.wasNull() ? null : rawEntityId;
        Timestamp timestamp = rs.getTimestamp("created_at");
        return new AuditLogRecord(
                rs.getLong("id"),
                rs.getString("actor_email"),
                rs.getString("action"),
                rs.getString("entity_type"),
                entityId,
                rs.getString("details"),
                timestamp != null ? timestamp.toLocalDateTime() : null
        );
    };

    private final JdbcTemplate jdbcTemplate;

    public JdbcAuditLogDao(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void record(String actorEmail, String action, String entityType, Long entityId, String details) {
        recordBatch(List.of(new AuditLogRecord(null, actorEmail, action, entityType, entityId, details, null)));
    }

    @Override
    public void recordBatch(List<AuditLogRecord> entries) {
        if (entries == null || entries.isEmpty()) {
            return;
        }

        try {
            jdbcTemplate.batchUpdate(INSERT_SQL, entries, entries.size(), (ps, entry) -> {
                ps.setString(1, truncate(entry.actorEmail(), 255, "system"));
                ps.setString(2, truncate(entry.action(), 80, "UNKNOWN"));
                ps.setString(3, truncate(entry.entityType(), 50, "SYSTEM"));
                if (entry.entityId() != null) {
                    ps.setLong(4, entry.entityId());
                } else {
                    ps.setNull(4, Types.BIGINT);
                }
                ps.setString(5, truncate(entry.details(), 500, ""));
            });
        } catch (DataAccessException ex) {
            // Audit failure should not expose database details to the caller.
            log.warn("Failed to persist JDBC audit log batch ({})", ex.getClass().getSimpleName());
        }
    }

    @Override
    public List<AuditLogRecord> findRecentLogs(int limit) {
        int safeLimit = Math.min(Math.max(1, limit), 100);
        try {
            return jdbcTemplate.query(SELECT_RECENT_SQL,
                    statement -> statement.setInt(1, safeLimit), AUDIT_LOG_ROW_MAPPER);
        } catch (DataAccessException ex) {
            log.error("JDBC error fetching recent audit logs ({})", ex.getClass().getSimpleName());
            throw new IllegalStateException("Failed to read audit logs via JDBC", ex);
        }
    }

    private String truncate(String value, int maxLen, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
    }
}
