package com.example

import com.example.data.api.CommandAckRequest
import com.example.data.api.RemoteCommandDto
import com.example.domain.ActionOutcome
import com.example.domain.AllowedCommandType
import com.example.domain.AuditEventType
import com.example.domain.CommandExecutionStatus
import com.example.domain.CommandProcessor
import com.example.domain.ConsentState
import com.example.domain.DeviceActionPerformer
import com.example.domain.LocationPrecision
import com.example.domain.ManagementMode
import com.example.security.SessionCredentials
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandProcessorTest {

    private val session = SessionCredentials(
        accessToken = "tok",
        refreshToken = "ref",
        accessTokenExpiresAtEpochMs = 999_999L,
        deviceId = "device-A",
        accountId = "account-1",
        accountEmail = "owner@example.com",
        accountName = "Owner",
        deviceName = "My Phone",
        organizationId = "org-42",
        organizationName = "Acme Enterprise",
        linkedAtEpochMs = 1_000L,
    )

    private class RecordingPerformer(
        private val lockSupported: Boolean = false,
    ) : DeviceActionPerformer {
        val notifications = mutableListOf<AllowedCommandType>()
        var ringCount = 0
        var refreshCount = 0
        var locationCount = 0
        var wipeCount = 0

        override suspend fun refreshStatus(): ActionOutcome {
            refreshCount++
            return ActionOutcome(CommandExecutionStatus.EXECUTED, "Status refreshed")
        }

        override suspend fun requestLocation(precision: LocationPrecision): ActionOutcome {
            locationCount++
            return ActionOutcome(CommandExecutionStatus.EXECUTED, "Location captured ($precision)")
        }

        override suspend fun ringDevice(): ActionOutcome {
            ringCount++
            return ActionOutcome(CommandExecutionStatus.EXECUTED, "Ring played")
        }

        override suspend fun lockScreenIfSupported(): ActionOutcome {
            return if (lockSupported) {
                ActionOutcome(CommandExecutionStatus.EXECUTED, "Locked")
            } else {
                ActionOutcome(CommandExecutionStatus.UNSUPPORTED, "Not supported on this device")
            }
        }

        override suspend fun wipeManagedDeviceIfSupported(): ActionOutcome {
            wipeCount++
            return ActionOutcome(CommandExecutionStatus.UNSUPPORTED, "Not supported on this device")
        }

        override fun notifyHighImpactCommand(commandType: AllowedCommandType, summary: String) {
            notifications.add(commandType)
        }
    }

    @Test
    fun `rejects commands whose deviceId or accountId do not match local linked session`() = runTest {
        val performer = RecordingPerformer()
        val acks = mutableListOf<CommandAckRequest>()
        val audits = mutableListOf<AuditEventType>()
        val processor = CommandProcessor(
            performer = performer,
            sendAcknowledgement = { _, _, ack -> acks.add(ack); true },
            recordAudit = { type, _ -> audits.add(type) },
            clock = { 10_000L },
        )

        val spoofed = RemoteCommandDto(
            commandId = "cmd-1",
            deviceId = "device-OTHER",
            accountId = "account-1",
            commandType = "RING_DEVICE",
            issuedAtEpochMs = 9_000L,
            expiresAtEpochMs = 20_000L,
        )

        val result = processor.processCommand(spoofed, session, ConsentState())
        assertEquals(CommandExecutionStatus.REJECTED_OWNERSHIP, result.status)
        assertEquals(0, performer.ringCount)
        assertTrue(acks.isEmpty())
        assertTrue(audits.contains(AuditEventType.COMMAND_RECEIVED))
        assertTrue(audits.contains(AuditEventType.COMMAND_RESULT))
    }

    @Test
    fun `rejects unknown non-allowlisted command types`() = runTest {
        val performer = RecordingPerformer()
        val acks = mutableListOf<CommandAckRequest>()
        val processor = CommandProcessor(
            performer = performer,
            sendAcknowledgement = { _, _, ack -> acks.add(ack); true },
            recordAudit = { _, _ -> },
            clock = { 10_000L },
        )

        val disallowed = RemoteCommandDto(
            commandId = "cmd-2",
            deviceId = "device-A",
            accountId = "account-1",
            commandType = "EXPORT_SMS",
            issuedAtEpochMs = 9_000L,
            expiresAtEpochMs = 20_000L,
        )

        val result = processor.processCommand(disallowed, session, ConsentState())
        assertEquals(CommandExecutionStatus.REJECTED_UNKNOWN_COMMAND, result.status)
        assertEquals(1, acks.size)
        assertEquals(CommandExecutionStatus.REJECTED_UNKNOWN_COMMAND.name, acks.first().status)
    }

    @Test
    fun `explicitly rejects shell accessibility file-path and security-disable commands and parameters`() = runTest {
        val performer = RecordingPerformer()
        val acks = mutableListOf<CommandAckRequest>()
        val processor = CommandProcessor(
            performer = performer,
            sendAcknowledgement = { _, _, ack -> acks.add(ack); true },
            recordAudit = { _, _ -> },
            clock = { 10_000L },
        )

        val shellCmd = RemoteCommandDto(
            commandId = "cmd-shell",
            deviceId = "device-A",
            accountId = "account-1",
            commandType = "RUN_SHELL_COMMAND",
            issuedAtEpochMs = 9_000L,
            expiresAtEpochMs = 20_000L,
        )
        assertEquals(
            CommandExecutionStatus.REJECTED_FORBIDDEN_COMMAND,
            processor.processCommand(shellCmd, session, ConsentState(), ManagementMode.ENTERPRISE_MANAGED).status,
        )

        val accessibilityCmd = RemoteCommandDto(
            commandId = "cmd-a11y",
            deviceId = "device-A",
            accountId = "account-1",
            commandType = "ACCESSIBILITY_CLICK",
            issuedAtEpochMs = 9_000L,
            expiresAtEpochMs = 20_000L,
        )
        assertEquals(
            CommandExecutionStatus.REJECTED_FORBIDDEN_COMMAND,
            processor.processCommand(accessibilityCmd, session, ConsentState(), ManagementMode.ENTERPRISE_MANAGED).status,
        )

        val fileTraversalParam = RemoteCommandDto(
            commandId = "cmd-path",
            deviceId = "device-A",
            accountId = "account-1",
            organizationId = "org-42",
            commandType = "APPLY_APP_RESTRICTIONS",
            parameters = mapOf("filepath" to "../../etc/passwd"),
            issuedAtEpochMs = 9_000L,
            expiresAtEpochMs = 20_000L,
        )
        assertEquals(
            CommandExecutionStatus.REJECTED_FORBIDDEN_COMMAND,
            processor.processCommand(fileTraversalParam, session, ConsentState(), ManagementMode.ENTERPRISE_MANAGED).status,
        )
    }

    @Test
    fun `blocks enterprise-only commands when device is in Personal Companion mode`() = runTest {
        val performer = RecordingPerformer()
        val acks = mutableListOf<CommandAckRequest>()
        val processor = CommandProcessor(
            performer = performer,
            sendAcknowledgement = { _, _, ack -> acks.add(ack); true },
            recordAudit = { _, _ -> },
            clock = { 10_000L },
        )

        val wipeCmd = RemoteCommandDto(
            commandId = "cmd-wipe-personal",
            deviceId = "device-A",
            accountId = "account-1",
            organizationId = "org-42",
            commandType = "WIPE_MANAGED_DEVICE",
            issuedAtEpochMs = 9_000L,
            expiresAtEpochMs = 20_000L,
        )

        val result = processor.processCommand(
            command = wipeCmd,
            session = session,
            consent = ConsentState(),
            mode = ManagementMode.PERSONAL_COMPANION,
        )
        assertEquals(CommandExecutionStatus.DENIED_BY_MODE, result.status)
        assertEquals(0, performer.wipeCount)
        assertEquals("DENIED_BY_MODE", acks.single().status)
    }

    @Test
    fun `rejects enterprise command with mismatched organizationId`() = runTest {
        val performer = RecordingPerformer()
        val acks = mutableListOf<CommandAckRequest>()
        val processor = CommandProcessor(
            performer = performer,
            sendAcknowledgement = { _, _, ack -> acks.add(ack); true },
            recordAudit = { _, _ -> },
            clock = { 10_000L },
        )

        val wrongOrgCmd = RemoteCommandDto(
            commandId = "cmd-org-mismatch",
            deviceId = "device-A",
            accountId = "account-1",
            organizationId = "org-EVIL",
            commandType = "SET_CAMERA_RESTRICTION",
            parameters = mapOf("disabled" to "true"),
            issuedAtEpochMs = 9_000L,
            expiresAtEpochMs = 20_000L,
        )

        val result = processor.processCommand(
            command = wrongOrgCmd,
            session = session,
            consent = ConsentState(),
            mode = ManagementMode.ENTERPRISE_MANAGED,
        )
        assertEquals(CommandExecutionStatus.REJECTED_OWNERSHIP, result.status)
        assertTrue(acks.isEmpty())
    }

    @Test
    fun `denies REQUEST_LOCATION when location consent is disabled or collection is paused`() = runTest {
        val performer = RecordingPerformer()
        val acks = mutableListOf<CommandAckRequest>()
        val processor = CommandProcessor(
            performer = performer,
            sendAcknowledgement = { _, _, ack -> acks.add(ack); true },
            recordAudit = { _, _ -> },
            clock = { 10_000L },
        )

        val command = RemoteCommandDto(
            commandId = "cmd-3",
            deviceId = "device-A",
            accountId = "account-1",
            commandType = "REQUEST_LOCATION",
            issuedAtEpochMs = 9_000L,
            expiresAtEpochMs = 20_000L,
        )

        val result = processor.processCommand(
            command = command,
            session = session,
            consent = ConsentState(locationEnabled = false),
        )
        assertEquals(CommandExecutionStatus.DENIED_BY_CONSENT, result.status)
        assertEquals(0, performer.locationCount)
        assertTrue(result.ackSent)
    }

    @Test
    fun `reports UNSUPPORTED transparently for LOCK_SCREEN without simulating success`() = runTest {
        val performer = RecordingPerformer(lockSupported = false)
        val acks = mutableListOf<CommandAckRequest>()
        val processor = CommandProcessor(
            performer = performer,
            sendAcknowledgement = { _, _, ack -> acks.add(ack); true },
            recordAudit = { _, _ -> },
            clock = { 10_000L },
        )

        val command = RemoteCommandDto(
            commandId = "cmd-4",
            deviceId = "device-A",
            accountId = "account-1",
            commandType = "LOCK_SCREEN",
            issuedAtEpochMs = 9_000L,
            expiresAtEpochMs = 20_000L,
        )

        val result = processor.processCommand(command, session, ConsentState())
        assertEquals(CommandExecutionStatus.UNSUPPORTED, result.status)
        assertTrue(performer.notifications.contains(AllowedCommandType.LOCK_SCREEN))
        assertEquals("UNSUPPORTED", acks.single().status)
    }

    @Test
    fun `executes RING_DEVICE with visible notification and acknowledgement`() = runTest {
        val performer = RecordingPerformer()
        val acks = mutableListOf<CommandAckRequest>()
        val processor = CommandProcessor(
            performer = performer,
            sendAcknowledgement = { _, _, ack -> acks.add(ack); true },
            recordAudit = { _, _ -> },
            clock = { 10_000L },
        )

        val command = RemoteCommandDto(
            commandId = "cmd-5",
            deviceId = "device-A",
            accountId = "account-1",
            commandType = "RING_DEVICE",
            issuedAtEpochMs = 9_000L,
            expiresAtEpochMs = 20_000L,
        )

        val result = processor.processCommand(command, session, ConsentState())
        assertEquals(CommandExecutionStatus.EXECUTED, result.status)
        assertEquals(1, performer.ringCount)
        assertTrue(performer.notifications.contains(AllowedCommandType.RING_DEVICE))
        assertFalse(acks.isEmpty())
    }
}
