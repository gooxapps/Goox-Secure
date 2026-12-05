package com.example.data.api

import com.squareup.moshi.FromJson
import com.squareup.moshi.JsonClass
import com.squareup.moshi.JsonReader
import com.squareup.moshi.ToJson

internal fun JsonReader.nextFlexibleString(): String? {
    return when (peek()) {
        JsonReader.Token.STRING -> nextString()
        JsonReader.Token.NUMBER -> nextString()
        JsonReader.Token.BOOLEAN -> nextBoolean().toString()
        JsonReader.Token.NULL -> {
            nextNull<Unit>()
            null
        }
        else -> {
            skipValue()
            null
        }
    }
}

class PairingClaimResponseJsonAdapter {
    @FromJson
    fun fromJson(reader: JsonReader): PairingClaimResponse {
        var success: Boolean? = null
        var deviceId: String? = null
        var deviceToken: String? = null
        var pairingSessionId: String? = null
        var claimConfirmationToken: String? = null
        var accountId: String? = null
        var accountEmail: String? = null
        var accountName: String? = null
        var deviceName: String? = null
        var organizationId: String? = null
        var organizationName: String? = null
        var expiresAtEpochMs: Long? = null
        var message: String? = null
        var error: String? = null

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "success" -> success = if (reader.peek() == JsonReader.Token.NULL) reader.nextNull() else reader.nextBoolean()
                "deviceId" -> deviceId = reader.nextFlexibleString()
                "deviceToken" -> deviceToken = reader.nextFlexibleString()
                "pairingSessionId" -> pairingSessionId = reader.nextFlexibleString()
                "claimConfirmationToken" -> claimConfirmationToken = reader.nextFlexibleString()
                "accountId" -> accountId = reader.nextFlexibleString()
                "accountEmail" -> accountEmail = reader.nextFlexibleString()
                "accountName" -> accountName = reader.nextFlexibleString()
                "deviceName" -> deviceName = reader.nextFlexibleString()
                "organizationId" -> organizationId = reader.nextFlexibleString()
                "organizationName" -> organizationName = reader.nextFlexibleString()
                "expiresAtEpochMs" -> expiresAtEpochMs = if (reader.peek() == JsonReader.Token.NULL) reader.nextNull() else reader.nextLong()
                "message" -> message = reader.nextFlexibleString()
                "error" -> error = reader.nextFlexibleString()
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return PairingClaimResponse(
            success = success,
            deviceId = deviceId,
            deviceToken = deviceToken,
            pairingSessionId = pairingSessionId,
            claimConfirmationToken = claimConfirmationToken,
            accountId = accountId,
            accountEmail = accountEmail,
            accountName = accountName,
            deviceName = deviceName,
            organizationId = organizationId,
            organizationName = organizationName,
            expiresAtEpochMs = expiresAtEpochMs,
            message = message,
            error = error,
        )
    }

    @ToJson
    fun toJson(value: PairingClaimResponse): Map<String, Any?> = mapOf(
        "success" to value.success,
        "deviceId" to value.deviceId,
        "deviceToken" to value.deviceToken,
    )
}

class BackendCommandItemDtoJsonAdapter {
    @FromJson
    fun fromJson(reader: JsonReader): BackendCommandItemDto {
        var id = ""
        var type = ""
        var deviceId: String? = null
        var accountId: String? = null
        var organizationId: String? = null
        val parameters = mutableMapOf<String, String>()
        var issuedAtEpochMs: Long? = null
        var expiresAtEpochMs: Long? = null

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "id" -> id = reader.nextFlexibleString().orEmpty()
                "type" -> type = reader.nextFlexibleString().orEmpty()
                "deviceId" -> deviceId = reader.nextFlexibleString()
                "accountId" -> accountId = reader.nextFlexibleString()
                "organizationId" -> organizationId = reader.nextFlexibleString()
                "parameters" -> {
                    if (reader.peek() == JsonReader.Token.NULL) {
                        reader.nextNull<Unit>()
                    } else {
                        reader.beginObject()
                        while (reader.hasNext()) {
                            val k = reader.nextName()
                            val v = reader.nextFlexibleString().orEmpty()
                            parameters[k] = v
                        }
                        reader.endObject()
                    }
                }
                "issuedAtEpochMs" -> issuedAtEpochMs = if (reader.peek() == JsonReader.Token.NULL) reader.nextNull() else reader.nextLong()
                "expiresAtEpochMs" -> expiresAtEpochMs = if (reader.peek() == JsonReader.Token.NULL) reader.nextNull() else reader.nextLong()
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return BackendCommandItemDto(
            id = id,
            type = type,
            deviceId = deviceId,
            accountId = accountId,
            organizationId = organizationId,
            parameters = parameters,
            issuedAtEpochMs = issuedAtEpochMs,
            expiresAtEpochMs = expiresAtEpochMs,
        )
    }

    @ToJson
    fun toJson(value: BackendCommandItemDto): Map<String, Any?> = mapOf(
        "id" to value.id,
        "type" to value.type,
    )
}

// --- Health ---

@JsonClass(generateAdapter = true)
data class HealthCheckResponse(
    val ok: Boolean = false,
    val service: String? = null,
)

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
    val code: String,
    val deviceModel: String,
    val androidVersion: String,
    val appVersion: String,
    val deviceName: String,
    val consentedCategories: List<String>,
    val managementMode: String = "PERSONAL_COMPANION",
    val enterpriseRole: String = "UNENROLLED",
)

data class PairingClaimResponse(
    val success: Boolean? = null,
    val deviceId: String? = null,
    val deviceToken: String? = null,
    val pairingSessionId: String? = null,
    val claimConfirmationToken: String? = null,
    val accountId: String? = null,
    val accountEmail: String? = null,
    val accountName: String? = null,
    val deviceName: String? = null,
    val organizationId: String? = null,
    val organizationName: String? = null,
    val expiresAtEpochMs: Long? = null,
    val message: String? = null,
    val error: String? = null,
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

// --- Telemetry (Local Queue Models & Backend Event Contract) ---

@JsonClass(generateAdapter = true)
data class DeviceHealthDto(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val androidVersion: String,
    val deviceModel: String,
    val appVersion: String,
    val networkConnected: Boolean,
    val networkType: String = "Unknown",
    val storageUsage: String = "Unavailable",
    val ramUsage: String = "Unavailable",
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
data class TelemetryEventRequest(
    val type: String,
    val payload: Map<String, Any>,
)

@JsonClass(generateAdapter = true)
data class TelemetryBatchRequest(
    val deviceId: String,
    val samples: List<TelemetrySampleDto>,
)

// --- Commands ---

data class BackendCommandItemDto(
    val id: String,
    val type: String,
    val deviceId: String? = null,
    val accountId: String? = null,
    val organizationId: String? = null,
    val parameters: Map<String, String> = emptyMap(),
    val issuedAtEpochMs: Long? = null,
    val expiresAtEpochMs: Long? = null,
)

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
    val result: String,
    val message: String = result,
    val completedAtEpochMs: Long = System.currentTimeMillis(),
)

@JsonClass(generateAdapter = true)
data class CommandAckResponse(
    val commandId: String? = null,
    val acknowledged: Boolean? = null,
    val success: Boolean? = null,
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
    val error: String? = null,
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
