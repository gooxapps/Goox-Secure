package com.example.domain

import com.example.data.api.DeviceHealthDto
import com.example.data.api.InstalledAppDto
import com.example.data.api.LocationSampleDto
import com.example.data.api.SecurityEventDto
import com.example.data.api.TelemetrySampleDto
import kotlin.math.roundToInt

/**
 * Enforces strict telemetry allowlisting against the user's active [ConsentState].
 * - Blocks all telemetry when collection is paused.
 * - Includes only explicitly consented categories (device health, optional location,
 *   optional permitted installed-app inventory, optional security events).
 * - Coarsens coordinates (~1.1 km grid) when approximate precision is selected.
 */
object TelemetryAllowlistFilter {

    fun filter(
        consent: ConsentState,
        deviceHealth: DeviceHealthSnapshot? = null,
        location: LocationReading? = null,
        installedApps: List<InstalledAppSummary>? = null,
        securityEvent: SecurityEventInput? = null,
        capturedAtEpochMs: Long = System.currentTimeMillis(),
    ): TelemetrySampleDto? {
        val normalized = consent.normalized()
        if (normalized.collectionPaused) {
            return null
        }

        val allowedHealth = if (normalized.deviceHealthEnabled && deviceHealth != null) {
            DeviceHealthDto(
                batteryPercent = deviceHealth.batteryPercent.coerceIn(0, 100),
                isCharging = deviceHealth.isCharging,
                androidVersion = deviceHealth.androidVersion,
                deviceModel = deviceHealth.deviceModel,
                appVersion = deviceHealth.appVersion,
                networkConnected = deviceHealth.isNetworkConnected,
                networkType = deviceHealth.networkType,
                storageUsage = deviceHealth.storageUsage,
                ramUsage = deviceHealth.ramUsage,
            )
        } else {
            null
        }

        val allowedLocation = if (normalized.locationEnabled && location != null) {
            val forceApprox = normalized.locationPrecision == LocationPrecision.APPROXIMATE || location.isApproximate
            val lat = if (forceApprox) coarsenCoordinate(location.latitude) else location.latitude
            val lng = if (forceApprox) coarsenCoordinate(location.longitude) else location.longitude
            val accuracy = if (forceApprox) maxOf(location.accuracyMeters, 1000f) else location.accuracyMeters
            LocationSampleDto(
                latitude = lat,
                longitude = lng,
                accuracyMeters = accuracy,
                precision = if (forceApprox) "APPROXIMATE" else "PRECISE",
            )
        } else {
            null
        }

        val allowedApps = if (normalized.appInventoryEnabled && !installedApps.isNullOrEmpty()) {
            installedApps.take(MAX_REPORTED_APPS).map { app ->
                InstalledAppDto(
                    packageName = app.packageName,
                    appLabel = app.appLabel.take(80),
                    versionName = app.versionName.take(32),
                )
            }
        } else {
            null
        }

        val allowedSecurityEvent = if (normalized.securityEventsEnabled && securityEvent != null) {
            SecurityEventDto(
                eventType = securityEvent.eventType.name,
                summary = securityEvent.summary.take(160),
                occurredAtEpochMs = securityEvent.occurredAtEpochMs,
            )
        } else {
            null
        }

        if (allowedHealth == null && allowedLocation == null && allowedApps == null && allowedSecurityEvent == null) {
            return null
        }

        return TelemetrySampleDto(
            capturedAtEpochMs = capturedAtEpochMs,
            deviceHealth = allowedHealth,
            location = allowedLocation,
            installedApps = allowedApps,
            securityEvent = allowedSecurityEvent,
        )
    }

    private fun coarsenCoordinate(value: Double): Double {
        return (value * 100.0).roundToInt() / 100.0
    }

    private const val MAX_REPORTED_APPS = 200
}
