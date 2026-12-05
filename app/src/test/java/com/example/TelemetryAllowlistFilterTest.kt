package com.example

import com.example.domain.AuditEventType
import com.example.domain.ConsentState
import com.example.domain.DeviceHealthSnapshot
import com.example.domain.LocationPrecision
import com.example.domain.LocationReading
import com.example.domain.SecurityEventInput
import com.example.domain.TelemetryAllowlistFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TelemetryAllowlistFilterTest {

    private val sampleHealth = DeviceHealthSnapshot(
        batteryPercent = 82,
        isCharging = true,
        androidVersion = "Android 15",
        deviceModel = "Pixel 9",
        appVersion = "1.0",
        isNetworkConnected = true,
        capturedAtEpochMs = 1_000L,
    )

    private val sampleLocation = LocationReading(
        latitude = 37.774929,
        longitude = -122.419416,
        accuracyMeters = 12f,
        isApproximate = false,
        capturedAtEpochMs = 1_000L,
    )

    private val sampleEvent = SecurityEventInput(
        eventType = AuditEventType.CONSENT_UPDATED,
        summary = "Updated consents",
        occurredAtEpochMs = 1_000L,
    )

    @Test
    fun `blocks all telemetry when collection is paused`() {
        val consent = ConsentState(
            deviceHealthEnabled = true,
            locationEnabled = true,
            securityEventsEnabled = true,
            collectionPaused = true,
        )
        val filtered = TelemetryAllowlistFilter.filter(
            consent = consent,
            deviceHealth = sampleHealth,
            location = sampleLocation,
            securityEvent = sampleEvent,
        )
        assertNull(filtered)
    }

    @Test
    fun `excludes categories disabled by user consent`() {
        val consent = ConsentState(
            deviceHealthEnabled = true,
            locationEnabled = false,
            securityEventsEnabled = false,
        )
        val filtered = TelemetryAllowlistFilter.filter(
            consent = consent,
            deviceHealth = sampleHealth,
            location = sampleLocation,
            securityEvent = sampleEvent,
        )
        assertNotNull(filtered)
        assertNotNull(filtered?.deviceHealth)
        assertNull(filtered?.location)
        assertNull(filtered?.securityEvent)
    }

    @Test
    fun `coarsens coordinates when approximate location precision is active`() {
        val consent = ConsentState(
            deviceHealthEnabled = false,
            locationEnabled = true,
            locationPrecision = LocationPrecision.APPROXIMATE,
            securityEventsEnabled = false,
        )
        val filtered = TelemetryAllowlistFilter.filter(
            consent = consent,
            location = sampleLocation,
        )
        val location = filtered?.location
        assertNotNull(location)
        assertEquals(37.77, location!!.latitude, 0.0001)
        assertEquals(-122.42, location.longitude, 0.0001)
        assertEquals("APPROXIMATE", location.precision)
        assertEquals(1000f, location.accuracyMeters, 0.01f)
    }

    @Test
    fun `preserves precise coordinates only when precise mode is enabled and reading is precise`() {
        val consent = ConsentState(
            deviceHealthEnabled = false,
            locationEnabled = true,
            locationPrecision = LocationPrecision.PRECISE,
            securityEventsEnabled = false,
        )
        val filtered = TelemetryAllowlistFilter.filter(
            consent = consent,
            location = sampleLocation,
        )
        val location = filtered?.location
        assertNotNull(location)
        assertEquals(37.774929, location!!.latitude, 0.000001)
        assertEquals("PRECISE", location.precision)
    }
}
