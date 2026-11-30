package com.eventmanagment.dao;

import com.eventmanagment.dto.AuditLogRecord;

import java.util.List;

/**
 * Direct JDBC contract for recording and querying security/domain audit trails.
 */
public interface AuditLogDao {

    void record(String actorEmail, String action, String entityType, Long entityId, String details);

    void recordBatch(List<AuditLogRecord> entries);

    List<AuditLogRecord> findRecentLogs(int limit);
}
