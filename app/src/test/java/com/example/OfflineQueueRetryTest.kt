package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.api.DeviceHealthDto
import com.example.data.api.NetworkModule
import com.example.data.api.TelemetrySampleDto
import com.example.data.local.EncryptedOfflineQueue
import com.example.data.local.GooxLocalDatabase
import com.example.security.JvmAesGcmCryptoProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineQueueRetryTest {

    private lateinit var db: GooxLocalDatabase
    private lateinit var queue: EncryptedOfflineQueue

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, GooxLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        queue = EncryptedOfflineQueue(
            queueDao = db.queueDao(),
            cryptoProvider = JvmAesGcmCryptoProvider(),
            moshi = NetworkModule.createMoshi(),
            maxTelemetryItems = 5,
            maxAuditItems = 5,
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `encrypts telemetry payload at rest in Room SQLite`() = runTest {
        val sample = TelemetrySampleDto(
            capturedAtEpochMs = 1_000L,
            deviceHealth = DeviceHealthDto(
                batteryPercent = 77,
                isCharging = false,
                androidVersion = "Android 15",
                deviceModel = "PixelSecretModel",
                appVersion = "1.0",
                networkConnected = false,
            ),
        )
        queue.enqueueTelemetry(sample)

        val rawRows = db.queueDao().getOldestTelemetry(10)
        assertEquals(1, rawRows.size)
        // Raw stored value must be AES-GCM ciphertext, not plaintext JSON
        assertFalse(rawRows.first().encryptedPayload.contains("PixelSecretModel"))

        val decrypted = queue.peekTelemetryBatch(10)
        assertEquals(1, decrypted.size)
        assertEquals("PixelSecretModel", decrypted.first().sample.deviceHealth?.deviceModel)
        assertEquals(77, decrypted.first().sample.deviceHealth?.batteryPercent)
    }

    @Test
    fun `enforces bounded queue capacity by pruning oldest items`() = runTest {
        for (i in 1..8) {
            queue.enqueueTelemetry(
                TelemetrySampleDto(
                    capturedAtEpochMs = i * 1_000L,
                    deviceHealth = DeviceHealthDto(
                        batteryPercent = i * 10,
                        isCharging = false,
                        androidVersion = "Android 15",
                        deviceModel = "Pixel",
                        appVersion = "1.0",
                        networkConnected = false,
                    ),
                ),
            )
        }

        val remaining = queue.peekTelemetryBatch(20)
        assertEquals(5, remaining.size)
        assertEquals(4_000L, remaining.first().sample.capturedAtEpochMs)
        assertEquals(8_000L, remaining.last().sample.capturedAtEpochMs)
    }

    @Test
    fun `tracks retry attempts on failure and removes rows on sync success`() = runTest {
        queue.enqueueTelemetry(
            TelemetrySampleDto(
                capturedAtEpochMs = 5_000L,
                deviceHealth = DeviceHealthDto(50, false, "15", "Pixel", "1.0", false),
            ),
        )

        val firstBatch = queue.peekTelemetryBatch(10)
        assertEquals(0, firstBatch.first().attemptCount)

        // Simulate transient offline failure -> increment retry counter
        queue.markTelemetryRetry(firstBatch.map { it.rowId })
        val secondBatch = queue.peekTelemetryBatch(10)
        assertEquals(1, secondBatch.first().attemptCount)

        // Simulate successful upload -> remove drained rows
        queue.removeTelemetry(secondBatch.map { it.rowId })
        assertTrue(queue.peekTelemetryBatch(10).isEmpty())
    }
}
