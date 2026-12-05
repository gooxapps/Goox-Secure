package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface QueueDao {

    @Query("SELECT COUNT(*) FROM queued_telemetry")
    fun observeTelemetryQueueCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM queued_audit_events")
    fun observeAuditQueueCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM queued_telemetry")
    suspend fun getTelemetryQueueCount(): Int

    @Query("SELECT COUNT(*) FROM queued_audit_events")
    suspend fun getAuditQueueCount(): Int

    @Query("SELECT * FROM queued_telemetry ORDER BY createdAtEpochMs ASC LIMIT :limit")
    suspend fun getOldestTelemetry(limit: Int): List<QueuedTelemetryEntity>

    @Query("SELECT * FROM queued_audit_events ORDER BY createdAtEpochMs ASC LIMIT :limit")
    suspend fun getOldestAudits(limit: Int): List<QueuedAuditEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTelemetry(item: QueuedTelemetryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAudit(item: QueuedAuditEntity): Long

    @Query(
        "DELETE FROM queued_telemetry WHERE id IN " +
            "(SELECT id FROM queued_telemetry ORDER BY createdAtEpochMs ASC LIMIT :excessCount)",
    )
    suspend fun pruneOldestTelemetry(excessCount: Int)

    @Query(
        "DELETE FROM queued_audit_events WHERE id IN " +
            "(SELECT id FROM queued_audit_events ORDER BY createdAtEpochMs ASC LIMIT :excessCount)",
    )
    suspend fun pruneOldestAudits(excessCount: Int)

    @Transaction
    suspend fun enqueueTelemetryBounded(item: QueuedTelemetryEntity, maxQueueSize: Int) {
        insertTelemetry(item)
        val count = getTelemetryQueueCount()
        if (count > maxQueueSize) {
            pruneOldestTelemetry(count - maxQueueSize)
        }
    }

    @Transaction
    suspend fun enqueueAuditBounded(item: QueuedAuditEntity, maxQueueSize: Int) {
        insertAudit(item)
        val count = getAuditQueueCount()
        if (count > maxQueueSize) {
            pruneOldestAudits(count - maxQueueSize)
        }
    }

    @Query("DELETE FROM queued_telemetry WHERE id IN (:ids)")
    suspend fun deleteTelemetryByIds(ids: List<Long>)

    @Query("DELETE FROM queued_audit_events WHERE id IN (:ids)")
    suspend fun deleteAuditsByIds(ids: List<Long>)

    @Query("UPDATE queued_telemetry SET attemptCount = attemptCount + 1 WHERE id IN (:ids)")
    suspend fun incrementTelemetryAttempts(ids: List<Long>)

    @Query("UPDATE queued_audit_events SET attemptCount = attemptCount + 1 WHERE id IN (:ids)")
    suspend fun incrementAuditAttempts(ids: List<Long>)

    @Query("DELETE FROM queued_telemetry")
    suspend fun clearAllTelemetry()

    @Query("DELETE FROM queued_audit_events")
    suspend fun clearAllAudits()
}
