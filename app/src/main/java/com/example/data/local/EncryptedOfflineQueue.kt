package com.example.data.local

import com.example.data.api.AuditEventDto
import com.example.data.api.TelemetrySampleDto
import com.example.security.CryptoProvider
import com.example.security.RedactingLogger
import com.squareup.moshi.Moshi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

data class DecryptedQueuedTelemetry(
    val rowId: Long,
    val sample: TelemetrySampleDto,
    val attemptCount: Int,
)

data class DecryptedQueuedAudit(
    val rowId: Long,
    val event: AuditEventDto,
    val attemptCount: Int,
)

/**
 * Encrypts permitted telemetry and audit events using Android Keystore AES-256-GCM before writing
 * them to Room, enforces strict queue size bounds, and supports bounded batch drains for WorkManager.
 */
class EncryptedOfflineQueue(
    private val queueDao: QueueDao,
    private val cryptoProvider: CryptoProvider,
    moshi: Moshi,
    private val maxTelemetryItems: Int = DEFAULT_MAX_TELEMETRY_ITEMS,
    private val maxAuditItems: Int = DEFAULT_MAX_AUDIT_ITEMS,
) {
    private val telemetryAdapter = moshi.adapter(TelemetrySampleDto::class.java)
    private val auditAdapter = moshi.adapter(AuditEventDto::class.java)

    val pendingTotalCount: Flow<Int> = combine(
        queueDao.observeTelemetryQueueCount(),
        queueDao.observeAuditQueueCount(),
    ) { telemetry, audits -> telemetry + audits }

    val pendingTelemetryCount: Flow<Int> = queueDao.observeTelemetryQueueCount()

    suspend fun enqueueTelemetry(sample: TelemetrySampleDto) {
        val categories = buildList {
            if (sample.deviceHealth != null) add("HEALTH")
            if (sample.location != null) add("LOCATION")
            if (sample.securityEvent != null) add("SECURITY")
        }.joinToString(",")
        val json = telemetryAdapter.toJson(sample)
        val encrypted = cryptoProvider.encrypt(json)
        queueDao.enqueueTelemetryBounded(
            item = QueuedTelemetryEntity(
                createdAtEpochMs = sample.capturedAtEpochMs,
                categorySummary = categories,
                encryptedPayload = encrypted,
            ),
            maxQueueSize = maxTelemetryItems,
        )
    }

    suspend fun enqueueAudit(event: AuditEventDto) {
        val json = auditAdapter.toJson(event)
        val encrypted = cryptoProvider.encrypt(json)
        queueDao.enqueueAuditBounded(
            item = QueuedAuditEntity(
                eventId = event.eventId,
                createdAtEpochMs = event.occurredAtEpochMs,
                eventType = event.eventType,
                encryptedPayload = encrypted,
            ),
            maxQueueSize = maxAuditItems,
        )
    }

    suspend fun peekTelemetryBatch(limit: Int = 25): List<DecryptedQueuedTelemetry> {
        val rows = queueDao.getOldestTelemetry(limit)
        val corruptedIds = mutableListOf<Long>()
        val decrypted = rows.mapNotNull { row ->
            runCatching {
                val json = cryptoProvider.decrypt(row.encryptedPayload)
                val sample = telemetryAdapter.fromJson(json)
                if (sample == null) {
                    corruptedIds.add(row.id)
                    null
                } else {
                    DecryptedQueuedTelemetry(row.id, sample, row.attemptCount)
                }
            }.onFailure {
                corruptedIds.add(row.id)
                RedactingLogger.w(TAG, "Dropped unreadable encrypted telemetry row ${row.id}")
            }.getOrNull()
        }
        if (corruptedIds.isNotEmpty()) {
            queueDao.deleteTelemetryByIds(corruptedIds)
        }
        return decrypted
    }

    suspend fun peekAuditBatch(limit: Int = 50): List<DecryptedQueuedAudit> {
        val rows = queueDao.getOldestAudits(limit)
        val corruptedIds = mutableListOf<Long>()
        val decrypted = rows.mapNotNull { row ->
            runCatching {
                val json = cryptoProvider.decrypt(row.encryptedPayload)
                val event = auditAdapter.fromJson(json)
                if (event == null) {
                    corruptedIds.add(row.id)
                    null
                } else {
                    DecryptedQueuedAudit(row.id, event, row.attemptCount)
                }
            }.onFailure {
                corruptedIds.add(row.id)
                RedactingLogger.w(TAG, "Dropped unreadable encrypted audit row ${row.id}")
            }.getOrNull()
        }
        if (corruptedIds.isNotEmpty()) {
            queueDao.deleteAuditsByIds(corruptedIds)
        }
        return decrypted
    }

    suspend fun removeTelemetry(ids: List<Long>) {
        if (ids.isNotEmpty()) queueDao.deleteTelemetryByIds(ids)
    }

    suspend fun removeAudits(ids: List<Long>) {
        if (ids.isNotEmpty()) queueDao.deleteAuditsByIds(ids)
    }

    suspend fun markTelemetryRetry(ids: List<Long>) {
        if (ids.isNotEmpty()) queueDao.incrementTelemetryAttempts(ids)
    }

    suspend fun markAuditRetry(ids: List<Long>) {
        if (ids.isNotEmpty()) queueDao.incrementAuditAttempts(ids)
    }

    suspend fun clearTelemetry() {
        queueDao.clearAllTelemetry()
    }

    suspend fun clearAll() {
        queueDao.clearAllTelemetry()
        queueDao.clearAllAudits()
    }

    companion object {
        private const val TAG = "EncryptedOfflineQueue"
        const val DEFAULT_MAX_TELEMETRY_ITEMS = 200
        const val DEFAULT_MAX_AUDIT_ITEMS = 500
    }
}
