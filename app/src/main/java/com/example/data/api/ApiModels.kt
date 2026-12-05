package com.example.data.api

import com.squareup.moshi.JsonClass

// --- Auth ---

@JsonClass(generateAdapter = true)
data class SignInRequest(
    val email: String,
    val password: String,
    val deviceMetadata: DeviceMetadataDto,
)

@JsonClass(generateAdapter = true)
data class RefreshTokenRequest(
    val refreshToken: String,
    val deviceId: String,
)

@JsonClass(generateAdapter = true)
data class AuthTokenResponse(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Long,
)

@JsonClass(generateAdapter = true)
data class RevokeSessionRequest(
    val deviceId: String,
    val refreshToken: String,
)

// --- Pairing ---

@JsonClass(generateAdapter = true)
data class DeviceMetadataDto(
    val deviceName: String,
    val model: String,
    val manufacturer: String,
    val androidVersion: String,
    val sdkInt: Int,
    val appVersion: String,
    val managementMode: String = "PERSONAL_COMPANION",
    val enterpriseRole: String = "UNENROLLED",
)

@JsonClass(generateAdapter = true)
data class PairingClaimRequest(
    val oneTimeCode: String,
    val deviceMetadata: DeviceMetadataDto,
)

@JsonClass(generateAdapter = true)
data class PairingClaimResponse(
    val pairingSessionId: String,
    val claimConfirmationToken: String,
    val accountId: String,
    val accountEmail: String,
    val accountName: String,
    val deviceName: String,
    val organizationId: String? = null,
    val organizationName: String? = null,
    val expiresAtEpochMs: Long,
)

@JsonClass(generateAdapter = true)
data class PairingConfirmRequest(
    val claimConfirmationToken: String,
    val deviceName: String,
    val managementMode: String = "PERSONAL_COMPANION",
)

@JsonClass(generateAdapter = true)
data class PairingConfirmResponse(
    val deviceId: String,
    val accountId: String,
    val accountEmail: String,
    val accountName: String,
    val deviceName: String,
    val organizationId: String? = null,
    val organizationName: String? = null,
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Long,
)

// --- Devices & Data Controls ---

@JsonClass(generateAdapter = true)
data class DeviceStatusResponse(
    val deviceId: String,
    val accountId: String,
    val accountEmail: String,
    val deviceName: String,
    val lastSyncedAtEpochMs: Long?,
    val serverStatus: String,
)

@JsonClass(generateAdapter = true)
data class UnlinkDeviceRequest(
    val reason: String = "USER_REQUESTED_UNLINK",
)

@JsonClass(generateAdapter = true)
data class DeleteDataRequest(
    val scope: String = "DEVICE_TELEMETRY_AND_EVENTS",
    val requestedAtEpochMs: Long,
)

@JsonClass(generateAdapter = true)
data class DeleteDataResponse(
    val requestId: String,
    val status: String,
    val estimatedCompletionHours: Int?,
)

@JsonClass(generateAdapter = true)
data class ExportDataInstructionsResponse(
    val dashboardExportUrl: String,
    val instructions: String,
    val formats: List<String>,
)

@JsonClass(generateAdapter = true)
data class PushTokenRequest(
    val fcmToken: String,
    val platform: String = "ANDROID",
)

// --- Consents ---

@JsonClass(generateAdapter = true)
data class ConsentSettingsDto(
    val managementMode: String = "PERSONAL_COMPANION",
    val deviceHealthEnabled: Boolean,
    val locationEnabled: Boolean,
    val locationPrecision: String,
    val continuousLocationEnabled: Boolean,
    val appInventoryEnabled: Boolean = false,
    val securityEventsEnabled: Boolean,
    val collectionPaused: Boolean,
    val updatedAtEpochMs: Long,
)

// --- Enterprise Policies ---

@JsonClass(generateAdapter = true)
data class EnterprisePolicyDto(
    val organizationId: String,
    val organizationName: String,
    val screenLockLevel: String = "NONE",
    val cameraRestricted: Boolean = false,
    val usbTransferRestricted: Boolean = false,
    val managedWifiSsid: String? = null,
    val restrictedPackages: List<String> = emptyList(),
    val updatedAtEpochMs: Long = 0L,
)

// --- Telemetry ---

@JsonClass(generateAdapter = true)
data class DeviceHealthDto(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val androidVersion: String,
    val deviceModel: String,
    val appVersion: String,
    val networkConnected: Boolean,
)

@JsonClass(generateAdapter = true)
data class LocationSampleDto(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val precision: String,
)

@JsonClass(generateAdapter = true)
data class InstalledAppDto(
    val packageName: String,
    val appLabel: String,
    val versionName: String,
)

@JsonClass(generateAdapter = true)
data class SecurityEventDto(
    val eventType: String,
    val summary: String,
    val occurredAtEpochMs: Long,
)

@JsonClass(generateAdapter = true)
data class TelemetrySampleDto(
    val capturedAtEpochMs: Long,
    val deviceHealth: DeviceHealthDto? = null,
    val location: LocationSampleDto? = null,
    val installedApps: List<InstalledAppDto>? = null,
    val securityEvent: SecurityEventDto? = null,
)

@JsonClass(generateAdapter = true)
data class TelemetryBatchRequest(
    val deviceId: String,
    val samples: List<TelemetrySampleDto>,
)

// --- Commands ---

@JsonClass(generateAdapter = true)
data class RemoteCommandDto(
    val commandId: String,
    val deviceId: String,
    val accountId: String,
    val organizationId: String? = null,
    val commandType: String,
    val parameters: Map<String, String> = emptyMap(),
    val issuedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
)

@JsonClass(generateAdapter = true)
data class PendingCommandsResponse(
    val commands: List<RemoteCommandDto>,
)

@JsonClass(generateAdapter = true)
data class CommandAckRequest(
    val status: String,
    val message: String,
    val completedAtEpochMs: Long,
)

@JsonClass(generateAdapter = true)
data class CommandAckResponse(
    val commandId: String,
    val acknowledged: Boolean,
)

// --- Audit Events ---

@JsonClass(generateAdapter = true)
data class AuditEventDto(
    val eventId: String,
    val eventType: String,
    val summary: String,
    val occurredAtEpochMs: Long,
)

@JsonClass(generateAdapter = true)
data class AuditEventBatchRequest(
    val deviceId: String,
    val events: List<AuditEventDto>,
)

// --- Errors ---

@JsonClass(generateAdapter = true)
data class ApiErrorResponse(
    val code: String? = null,
    val message: String? = null,
)

sealed interface ApiResult<out T> {
    data class Success<T>(val data: T) : ApiResult<T>
    data class HttpError(
        val statusCode: Int,
        val errorCode: String?,
        val message: String,
        val isRetryable: Boolean,
    ) : ApiResult<Nothing>
    data class Unauthorized(val message: String) : ApiResult<Nothing>
    data class NetworkError(val message: String, val isRetryable: Boolean = true) : ApiResult<Nothing>
    data class ValidationError(val message: String) : ApiResult<Nothing>
}
