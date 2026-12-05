package com.example.domain

import com.example.data.api.CommandAckRequest
import com.example.data.api.RemoteCommandDto
import com.example.security.SessionCredentials

data class ActionOutcome(
    val status: CommandExecutionStatus,
    val message: String,
)

interface DeviceActionPerformer {
    suspend fun refreshStatus(): ActionOutcome
    suspend fun requestLocation(precision: LocationPrecision): ActionOutcome
    suspend fun ringDevice(): ActionOutcome
    suspend fun lockScreenIfSupported(): ActionOutcome
    suspend fun syncOrganizationPolicies(): ActionOutcome =
        ActionOutcome(CommandExecutionStatus.UNSUPPORTED, "Not supported on this device.")
    suspend fun configureManagedWifi(ssid: String, passphrase: String?, isWpa3: Boolean): ActionOutcome =
        ActionOutcome(CommandExecutionStatus.UNSUPPORTED, "Not supported on this device.")
    suspend fun applyAppRestriction(packageName: String, restricted: Boolean): ActionOutcome =
        ActionOutcome(CommandExecutionStatus.UNSUPPORTED, "Not supported on this device.")
    suspend fun applyScreenLockPolicy(level: ScreenLockPolicyLevel): ActionOutcome =
        ActionOutcome(CommandExecutionStatus.UNSUPPORTED, "Not supported on this device.")
    suspend fun setCameraRestriction(disabled: Boolean): ActionOutcome =
        ActionOutcome(CommandExecutionStatus.UNSUPPORTED, "Not supported on this device.")
    suspend fun setUsbTransferRestriction(disabled: Boolean): ActionOutcome =
        ActionOutcome(CommandExecutionStatus.UNSUPPORTED, "Not supported on this device.")
    suspend fun wipeManagedDeviceIfSupported(): ActionOutcome =
        ActionOutcome(CommandExecutionStatus.UNSUPPORTED, "Not supported on this device.")
    fun notifyHighImpactCommand(commandType: AllowedCommandType, summary: String)
}

data class CommandHandlingResult(
    val commandId: String,
    val status: CommandExecutionStatus,
    val message: String,
    val ackSent: Boolean,
)

/**
 * Ownership-safe, mode-aware, strictly allowlisted remote command processor.
 * - Rejects arbitrary shell commands, accessibility actions, arbitrary file paths, and security-control disables.
 * - Enforces Personal vs Enterprise mode boundaries (enterprise commands never run in Personal Companion mode).
 * - Enforces server-side & local ownership (deviceId, accountId, and organizationId for enterprise commands).
 * - Reports UNSUPPORTED ("Not supported on this device") rather than simulating success.
 */
class CommandProcessor(
    private val performer: DeviceActionPerformer,
    private val sendAcknowledgement: suspend (deviceId: String, commandId: String, ack: CommandAckRequest) -> Boolean,
    private val recordAudit: suspend (AuditEventType, String) -> Unit,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {

    suspend fun processCommand(
        command: RemoteCommandDto,
        session: SessionCredentials,
        consent: ConsentState,
        mode: ManagementMode = ManagementMode.PERSONAL_COMPANION,
    ): CommandHandlingResult {
        val now = clock()
        recordAudit(
            AuditEventType.COMMAND_RECEIVED,
            "Received command ${command.commandType} (${command.commandId}) in ${mode.displayName}",
        )

        // 1. Server ownership & local session binding verification
        if (command.deviceId != session.deviceId || command.accountId != session.accountId) {
            val message = "Rejected command due to device/account ownership mismatch."
            recordAudit(AuditEventType.COMMAND_RESULT, "${command.commandId}: REJECTED_OWNERSHIP")
            return CommandHandlingResult(
                commandId = command.commandId,
                status = CommandExecutionStatus.REJECTED_OWNERSHIP,
                message = message,
                ackSent = false,
            )
        }

        // 2. Reject explicitly forbidden surveillance / shell / file-path / security-bypass payloads
        if (AllowedCommandType.isExplicitlyForbidden(command.commandType) || hasForbiddenParameter(command.parameters)) {
            val message = "Rejected prohibited command or parameter: arbitrary shell, accessibility, file-path, and security-bypass actions are blocked."
            val ackSent = sendAcknowledgement(
                session.deviceId,
                command.commandId,
                CommandAckRequest(
                    status = CommandExecutionStatus.REJECTED_FORBIDDEN_COMMAND.name,
                    result = message,
                    message = message,
                    completedAtEpochMs = now,
                ),
            )
            recordAudit(AuditEventType.COMMAND_RESULT, "${command.commandId}: REJECTED_FORBIDDEN_COMMAND")
            return CommandHandlingResult(
                commandId = command.commandId,
                status = CommandExecutionStatus.REJECTED_FORBIDDEN_COMMAND,
                message = message,
                ackSent = ackSent,
            )
        }

        // 3. Expiry check
        if (command.expiresAtEpochMs <= now) {
            val message = "Ignored expired command (${command.commandId})."
            val ackSent = sendAcknowledgement(
                session.deviceId,
                command.commandId,
                CommandAckRequest(
                    status = CommandExecutionStatus.FAILED.name,
                    result = message,
                    message = message,
                    completedAtEpochMs = now,
                ),
            )
            recordAudit(AuditEventType.COMMAND_RESULT, "${command.commandId}: EXPIRED")
            return CommandHandlingResult(
                commandId = command.commandId,
                status = CommandExecutionStatus.FAILED,
                message = message,
                ackSent = ackSent,
            )
        }

        // 4. Explicit allowlist check
        val allowedType = AllowedCommandType.parseOrNull(command.commandType)
        if (allowedType == null) {
            val message = "Rejected unsupported command type: ${command.commandType}."
            val ackSent = sendAcknowledgement(
                session.deviceId,
                command.commandId,
                CommandAckRequest(
                    status = CommandExecutionStatus.REJECTED_UNKNOWN_COMMAND.name,
                    result = message,
                    message = message,
                    completedAtEpochMs = now,
                ),
            )
            recordAudit(AuditEventType.COMMAND_RESULT, "${command.commandId}: REJECTED_UNKNOWN_COMMAND")
            return CommandHandlingResult(
                commandId = command.commandId,
                status = CommandExecutionStatus.REJECTED_UNKNOWN_COMMAND,
                message = message,
                ackSent = ackSent,
            )
        }

        // 5. Mode separation & organization ownership verification for Enterprise-only commands
        if (allowedType.requiresEnterpriseMode && mode != ManagementMode.ENTERPRISE_MANAGED) {
            val message = "${allowedType.name} is restricted to Enterprise Managed-Device mode and is blocked in Personal Companion mode."
            val ackSent = sendAcknowledgement(
                session.deviceId,
                command.commandId,
                CommandAckRequest(
                    status = CommandExecutionStatus.DENIED_BY_MODE.name,
                    result = message,
                    message = message,
                    completedAtEpochMs = now,
                ),
            )
            recordAudit(AuditEventType.COMMAND_RESULT, "${command.commandId}: DENIED_BY_MODE")
            return CommandHandlingResult(
                commandId = command.commandId,
                status = CommandExecutionStatus.DENIED_BY_MODE,
                message = message,
                ackSent = ackSent,
            )
        }

        if (allowedType.requiresEnterpriseMode &&
            !session.organizationId.isNullOrBlank() &&
            command.organizationId != session.organizationId
        ) {
            val message = "Rejected enterprise command due to organization ownership mismatch."
            recordAudit(AuditEventType.COMMAND_RESULT, "${command.commandId}: REJECTED_OWNERSHIP_ORG")
            return CommandHandlingResult(
                commandId = command.commandId,
                status = CommandExecutionStatus.REJECTED_OWNERSHIP,
                message = message,
                ackSent = false,
            )
        }

        // 6. Consent & pause enforcement + capability execution
        val normalizedConsent = consent.normalized()
        val outcome = when (allowedType) {
            AllowedCommandType.REFRESH_STATUS -> {
                if (normalizedConsent.collectionPaused) {
                    ActionOutcome(
                        status = CommandExecutionStatus.DENIED_BY_CONSENT,
                        message = "Collection is currently paused by the user.",
                    )
                } else {
                    performer.refreshStatus()
                }
            }

            AllowedCommandType.REQUEST_LOCATION -> {
                if (normalizedConsent.collectionPaused || !normalizedConsent.locationEnabled) {
                    ActionOutcome(
                        status = CommandExecutionStatus.DENIED_BY_CONSENT,
                        message = "Location sharing is disabled or collection is paused.",
                    )
                } else {
                    performer.notifyHighImpactCommand(
                        commandType = AllowedCommandType.REQUEST_LOCATION,
                        summary = "Your GOOX Secure dashboard requested a location update.",
                    )
                    performer.requestLocation(normalizedConsent.locationPrecision)
                }
            }

            AllowedCommandType.RING_DEVICE -> {
                performer.notifyHighImpactCommand(
                    commandType = AllowedCommandType.RING_DEVICE,
                    summary = "Your GOOX Secure dashboard triggered a device ring alert.",
                )
                performer.ringDevice()
            }

            AllowedCommandType.LOCK_SCREEN -> {
                performer.notifyHighImpactCommand(
                    commandType = AllowedCommandType.LOCK_SCREEN,
                    summary = "Your GOOX Secure dashboard requested a screen lock.",
                )
                performer.lockScreenIfSupported()
            }

            AllowedCommandType.SYNC_ORG_POLICIES -> {
                performer.syncOrganizationPolicies()
            }

            AllowedCommandType.CONFIGURE_MANAGED_WIFI -> {
                val ssid = command.parameters["ssid"].orEmpty()
                val passphrase = command.parameters["passphrase"]
                val isWpa3 = command.parameters["security"]?.equals("WPA3", ignoreCase = true) == true
                performer.notifyHighImpactCommand(
                    commandType = AllowedCommandType.CONFIGURE_MANAGED_WIFI,
                    summary = "Organization administrator updated managed Wi-Fi configuration.",
                )
                performer.configureManagedWifi(ssid, passphrase, isWpa3)
            }

            AllowedCommandType.APPLY_APP_RESTRICTIONS -> {
                val pkg = command.parameters["packageName"].orEmpty()
                val restricted = command.parameters["restricted"]?.toBooleanStrictOrNull() ?: true
                performer.notifyHighImpactCommand(
                    commandType = AllowedCommandType.APPLY_APP_RESTRICTIONS,
                    summary = "Organization administrator updated app restriction for $pkg.",
                )
                performer.applyAppRestriction(pkg, restricted)
            }

            AllowedCommandType.APPLY_SCREEN_LOCK_POLICY -> {
                val level = runCatching {
                    ScreenLockPolicyLevel.valueOf(command.parameters["level"].orEmpty().uppercase())
                }.getOrDefault(ScreenLockPolicyLevel.MEDIUM)
                performer.notifyHighImpactCommand(
                    commandType = AllowedCommandType.APPLY_SCREEN_LOCK_POLICY,
                    summary = "Organization administrator applied screen-lock policy (${level.displayLabel}).",
                )
                performer.applyScreenLockPolicy(level)
            }

            AllowedCommandType.SET_CAMERA_RESTRICTION -> {
                val disabled = command.parameters["disabled"]?.toBooleanStrictOrNull() ?: true
                performer.notifyHighImpactCommand(
                    commandType = AllowedCommandType.SET_CAMERA_RESTRICTION,
                    summary = "Organization administrator ${if (disabled) "restricted" else "enabled"} device camera.",
                )
                performer.setCameraRestriction(disabled)
            }

            AllowedCommandType.SET_USB_RESTRICTION -> {
                val disabled = command.parameters["disabled"]?.toBooleanStrictOrNull() ?: true
                performer.notifyHighImpactCommand(
                    commandType = AllowedCommandType.SET_USB_RESTRICTION,
                    summary = "Organization administrator ${if (disabled) "restricted" else "allowed"} USB data transfer.",
                )
                performer.setUsbTransferRestriction(disabled)
            }

            AllowedCommandType.WIPE_MANAGED_DEVICE -> {
                performer.notifyHighImpactCommand(
                    commandType = AllowedCommandType.WIPE_MANAGED_DEVICE,
                    summary = "Organization administrator requested managed-device wipe.",
                )
                performer.wipeManagedDeviceIfSupported()
            }
        }

        // 7. Send authenticated acknowledgement and record audit trail
        val completedAt = clock()
        val ackStatus = when (outcome.status) {
            CommandExecutionStatus.EXECUTED -> "COMPLETED"
            else -> outcome.status.name
        }
        val ackSent = sendAcknowledgement(
            session.deviceId,
            command.commandId,
            CommandAckRequest(
                status = ackStatus,
                result = outcome.message,
                message = outcome.message,
                completedAtEpochMs = completedAt,
            ),
        )
        recordAudit(
            AuditEventType.COMMAND_RESULT,
            "${allowedType.name}: ${outcome.status.name} — ${outcome.message}",
        )

        return CommandHandlingResult(
            commandId = command.commandId,
            status = outcome.status,
            message = outcome.message,
            ackSent = ackSent,
        )
    }

    private fun hasForbiddenParameter(params: Map<String, String>): Boolean {
        val forbiddenKeys = setOf("shell", "cmd", "command", "filepath", "file_path", "path", "accessibility_action")
        return params.any { (key, value) ->
            val lowerKey = key.lowercase()
            lowerKey in forbiddenKeys ||
                value.contains("../") ||
                value.contains("/data/") ||
                value.contains("/sdcard/") ||
                value.contains("rm -rf") ||
                value.contains("pm disable")
        }
    }
}
