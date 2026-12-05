package com.example.domain

enum class ManagementMode(val displayName: String) {
    PERSONAL_COMPANION("Personal Companion"),
    ENTERPRISE_MANAGED("Enterprise Managed-Device"),
}

enum class EnterpriseRole(val displayName: String) {
    UNENROLLED("Not Enrolled (Reduced Mode)"),
    PROFILE_OWNER("Work Profile Owner"),
    DEVICE_OWNER("Company-Owned Device Owner"),
}

enum class ScreenLockPolicyLevel(val displayLabel: String) {
    NONE("No extra requirement"),
    LOW("Low complexity"),
    MEDIUM("Medium complexity (PIN/Password)"),
    HIGH("High complexity (Strong PIN/Password)"),
}

enum class LocationPrecision {
    APPROXIMATE,
    PRECISE,
}

enum class ConnectionState {
    ONLINE,
    OFFLINE,
    SYNCING,
    PAUSED,
    AUTH_REQUIRED,
}

enum class AllowedCommandType(val requiresEnterpriseMode: Boolean) {
    // Safe commands permitted in both Personal Companion & Enterprise Managed modes
    REFRESH_STATUS(requiresEnterpriseMode = false),
    REQUEST_LOCATION(requiresEnterpriseMode = false),
    RING_DEVICE(requiresEnterpriseMode = false),
    LOCK_SCREEN(requiresEnterpriseMode = false),

    // Enterprise-only allowlisted MDM commands (never accepted in Personal Companion mode)
    SYNC_ORG_POLICIES(requiresEnterpriseMode = true),
    CONFIGURE_MANAGED_WIFI(requiresEnterpriseMode = true),
    APPLY_APP_RESTRICTIONS(requiresEnterpriseMode = true),
    APPLY_SCREEN_LOCK_POLICY(requiresEnterpriseMode = true),
    SET_CAMERA_RESTRICTION(requiresEnterpriseMode = true),
    SET_USB_RESTRICTION(requiresEnterpriseMode = true),
    WIPE_MANAGED_DEVICE(requiresEnterpriseMode = true),
    ;

    companion object {
        private val forbiddenKeywords = listOf(
            "SHELL", "EXEC", "ADB", "ROOT", "SU_", "ACCESSIBILITY", "KEYLOG", "SCRAPE",
            "SCREENSHOT", "SCREEN_CAPTURE", "CALL_AUDIO", "MIC_", "CAMERA_CAPTURE",
            "READ_FILE", "EXFIL", "DISABLE_SECURITY", "DISABLE_PLAY_PROTECT",
            "BLOCK_FACTORY_RESET", "HIDE_APP", "CAMOUFLAGE",
        )

        fun isExplicitlyForbidden(raw: String?): Boolean {
            if (raw.isNullOrBlank()) return false
            val upper = raw.trim().uppercase()
            return forbiddenKeywords.any { upper.contains(it) }
        }

        fun parseOrNull(raw: String?): AllowedCommandType? {
            if (raw.isNullOrBlank() || isExplicitlyForbidden(raw)) return null
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
        }
    }
}

enum class CommandExecutionStatus {
    EXECUTED,
    UNSUPPORTED,
    DENIED_BY_CONSENT,
    DENIED_BY_MODE,
    REJECTED_OWNERSHIP,
    REJECTED_UNKNOWN_COMMAND,
    REJECTED_FORBIDDEN_COMMAND,
    FAILED,
}

enum class AuditEventType {
    MODE_SELECTED,
    ONBOARDING_STEP_COMPLETED,
    PAIR_CLAIMED,
    PAIR_CONFIRMED,
    UNLINKED,
    SESSION_REVOKED,
    PERMISSION_CHANGED,
    CONSENT_UPDATED,
    COLLECTION_PAUSED,
    COLLECTION_RESUMED,
    ENTERPRISE_ENROLLMENT_CHECKED,
    ENTERPRISE_POLICY_APPLIED,
    ENTERPRISE_POLICY_UNSUPPORTED,
    COMMAND_RECEIVED,
    COMMAND_RESULT,
    DELETE_DATA_REQUESTED,
    EXPORT_INSTRUCTIONS_VIEWED,
}

data class ConsentState(
    val deviceHealthEnabled: Boolean = true,
    val locationEnabled: Boolean = false,
    val locationPrecision: LocationPrecision = LocationPrecision.APPROXIMATE,
    val continuousLocationEnabled: Boolean = false,
    val appInventoryEnabled: Boolean = false,
    val securityEventsEnabled: Boolean = true,
    val collectionPaused: Boolean = false,
) {
    /**
     * Enforces valid consent invariants:
     * - Continuous location cannot stay enabled when base location is disabled.
     * - Disabling location resets precision to APPROXIMATE by default for data minimization.
     * - Pausing collection stops continuous location immediately.
     */
    fun normalized(): ConsentState {
        val normalizedContinuous = if (!locationEnabled || collectionPaused) {
            false
        } else {
            continuousLocationEnabled
        }
        val normalizedPrecision = if (!locationEnabled) {
            LocationPrecision.APPROXIMATE
        } else {
            locationPrecision
        }
        return copy(
            locationPrecision = normalizedPrecision,
            continuousLocationEnabled = normalizedContinuous,
        )
    }

    fun withDeviceHealth(enabled: Boolean): ConsentState = copy(deviceHealthEnabled = enabled).normalized()

    fun withLocation(enabled: Boolean): ConsentState = copy(locationEnabled = enabled).normalized()

    fun withLocationPrecision(precision: LocationPrecision): ConsentState {
        if (!locationEnabled) return this.normalized()
        return copy(locationPrecision = precision).normalized()
    }

    fun withContinuousLocation(enabled: Boolean): ConsentState {
        if (!locationEnabled || collectionPaused) return copy(continuousLocationEnabled = false).normalized()
        return copy(continuousLocationEnabled = enabled).normalized()
    }

    fun withAppInventory(enabled: Boolean): ConsentState = copy(appInventoryEnabled = enabled).normalized()

    fun withSecurityEvents(enabled: Boolean): ConsentState = copy(securityEventsEnabled = enabled).normalized()

    fun withPaused(paused: Boolean): ConsentState = copy(collectionPaused = paused).normalized()

    fun enabledCategoryLabels(): List<String> {
        if (collectionPaused) return emptyList()
        return buildList {
            if (deviceHealthEnabled) add("Device Health")
            if (locationEnabled) {
                val suffix = when {
                    continuousLocationEnabled -> "Continuous • ${locationPrecision.name.lowercase().replaceFirstChar(Char::uppercase)}"
                    else -> locationPrecision.name.lowercase().replaceFirstChar(Char::uppercase)
                }
                add("Location ($suffix)")
            }
            if (appInventoryEnabled) add("App Inventory")
            if (securityEventsEnabled) add("Security Events")
        }
    }
}

data class EnterprisePolicyState(
    val organizationId: String? = null,
    val organizationName: String = "",
    val screenLockLevel: ScreenLockPolicyLevel = ScreenLockPolicyLevel.NONE,
    val cameraRestricted: Boolean = false,
    val usbTransferRestricted: Boolean = false,
    val managedWifiSsid: String? = null,
    val restrictedPackages: List<String> = emptyList(),
)

data class InstalledAppSummary(
    val packageName: String,
    val appLabel: String,
    val versionName: String,
)

data class DeviceHealthSnapshot(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val androidVersion: String,
    val deviceModel: String,
    val appVersion: String,
    val isNetworkConnected: Boolean,
    val capturedAtEpochMs: Long,
)

data class LocationReading(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val isApproximate: Boolean,
    val capturedAtEpochMs: Long,
)

data class SecurityEventInput(
    val eventType: AuditEventType,
    val summary: String,
    val occurredAtEpochMs: Long,
)

data class PendingLinkConfirmation(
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

data class LocalAuditRecord(
    val id: String,
    val eventType: AuditEventType,
    val summary: String,
    val timestampEpochMs: Long,
)

sealed interface PairingInputResult {
    data class Valid(
        val sessionId: String,
        val oneTimeCode: String,
    ) : PairingInputResult

    data class Invalid(val reason: String) : PairingInputResult
}

object PairingValidation {
    private val sessionIdRegex = Regex("^[A-Za-z0-9_-]{6,64}$")
    private val shortCodeRegex = Regex("^[A-Za-z0-9-]{6,32}$")
    private val emailRegex = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    /**
     * Parses either a direct short-lived code (e.g. "GOOX-4829-AF10") or a structured dashboard QR
     * payload (e.g. "goox://pair?session=ps_abc123&code=4829AF10"). Never accepts arbitrary URLs
     * as API host overrides.
     */
    fun parsePairingInput(rawInput: String): PairingInputResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return PairingInputResult.Invalid("Enter a pairing code or QR payload from your GOOX Secure dashboard.")
        }
        if (trimmed.length > 256) {
            return PairingInputResult.Invalid("Pairing input is too long.")
        }

        if (trimmed.startsWith("goox://pair?", ignoreCase = true)) {
            val query = trimmed.substringAfter("?", missingDelimiterValue = "")
            val params = query.split("&")
                .mapNotNull { part ->
                    val idx = part.indexOf('=')
                    if (idx <= 0) null else part.substring(0, idx).lowercase() to part.substring(idx + 1)
                }
                .toMap()
            val session = params["session"]?.trim().orEmpty()
            val code = params["code"]?.trim().orEmpty()
            if (!sessionIdRegex.matches(session)) {
                return PairingInputResult.Invalid("QR payload is missing a valid pairing session ID.")
            }
            if (!shortCodeRegex.matches(code)) {
                return PairingInputResult.Invalid("QR payload is missing a valid one-time pairing code.")
            }
            return PairingInputResult.Valid(sessionId = session, oneTimeCode = code)
        }

        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return PairingInputResult.Invalid("Web URLs are not accepted here. Paste the one-time pairing code or goox://pair QR string.")
        }

        if (!shortCodeRegex.matches(trimmed)) {
            return PairingInputResult.Invalid("Pairing code must be 6–32 alphanumeric or hyphen characters.")
        }

        val normalizedSessionId = trimmed.uppercase()
        return PairingInputResult.Valid(
            sessionId = normalizedSessionId,
            oneTimeCode = normalizedSessionId,
        )
    }

    fun validateDeviceName(name: String): String? {
        val trimmed = name.trim()
        return when {
            trimmed.length < 2 -> "Device name must be at least 2 characters."
            trimmed.length > 60 -> "Device name must be 60 characters or fewer."
            else -> null
        }
    }

    fun validateSignInCredentials(email: String, password: String): String? {
        val trimmedEmail = email.trim()
        return when {
            !emailRegex.matches(trimmedEmail) -> "Enter a valid GOOX Secure account email address."
            password.length < 8 -> "Password must be at least 8 characters."
            else -> null
        }
    }
}
