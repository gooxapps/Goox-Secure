package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Encrypted offline telemetry queue row. [encryptedPayload] holds AES-256-GCM ciphertext
 * produced by KeystoreCryptoManager before insertion into Room.
 */
@Entity(tableName = "queued_telemetry")
data class QueuedTelemetryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val createdAtEpochMs: Long,
    val categorySummary: String,
    val encryptedPayload: String,
    val attemptCount: Int = 0,
)

/**
 * Encrypted offline audit event queue row.
 */
@Entity(tableName = "queued_audit_events")
data class QueuedAuditEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val eventId: String,
    val createdAtEpochMs: Long,
    val eventType: String,
    val encryptedPayload: String,
    val attemptCount: Int = 0,
)
