package com.example.system

import com.example.domain.ActionOutcome
import com.example.domain.AllowedCommandType
import com.example.domain.CommandExecutionStatus
import com.example.domain.DeviceActionPerformer
import com.example.domain.LocationPrecision
import com.example.domain.ScreenLockPolicyLevel
import com.example.enterprise.EnterpriseActionResult
import com.example.enterprise.EnterprisePolicyController

/**
 * Production Android implementation of [DeviceActionPerformer].
 * Delegates Enterprise actions to [EnterprisePolicyController] and NEVER simulates success
 * when Android Enterprise Device Owner / Profile Owner enrollment is absent.
 */
class AndroidDeviceActionPerformer(
    private val enterpriseController: EnterprisePolicyController,
    private val notificationHelper: NotificationHelper,
    private val onRefreshStatus: suspend () -> Boolean,
    private val onCaptureLocation: suspend (LocationPrecision) -> Boolean,
    private val onSyncPolicies: suspend () -> ActionOutcome,
) : DeviceActionPerformer {

    override suspend fun refreshStatus(): ActionOutcome {
        val synced = onRefreshStatus()
        return if (synced) {
            ActionOutcome(
                status = CommandExecutionStatus.EXECUTED,
                message = "Device health status refreshed and uploaded.",
            )
        } else {
            ActionOutcome(
                status = CommandExecutionStatus.EXECUTED,
                message = "Device health snapshot encrypted and queued for sync.",
            )
        }
    }

    override suspend fun requestLocation(precision: LocationPrecision): ActionOutcome {
        val captured = onCaptureLocation(precision)
        return if (captured) {
            ActionOutcome(
                status = CommandExecutionStatus.EXECUTED,
                message = "Location (${precision.name.lowercase()}) captured with user consent.",
            )
        } else {
            ActionOutcome(
                status = CommandExecutionStatus.UNSUPPORTED,
                message = "Not supported on this device: location permission is declined or no location fix is available.",
            )
        }
    }

    override suspend fun ringDevice(): ActionOutcome {
        val played = notificationHelper.playDeviceRingAlert()
        return if (played) {
            ActionOutcome(
                status = CommandExecutionStatus.EXECUTED,
                message = "Visible alert notification shown and audible ring played.",
            )
        } else {
            ActionOutcome(
                status = CommandExecutionStatus.EXECUTED,
                message = "Visible alert notification shown (device audio unavailable).",
            )
        }
    }

    override suspend fun lockScreenIfSupported(): ActionOutcome {
        return mapEnterpriseResult(enterpriseController.lockManagedDevice())
    }

    override suspend fun syncOrganizationPolicies(): ActionOutcome {
        return onSyncPolicies()
    }

    override suspend fun configureManagedWifi(
        ssid: String,
        passphrase: String?,
        isWpa3: Boolean,
    ): ActionOutcome {
        return mapEnterpriseResult(enterpriseController.configureManagedWifi(ssid, passphrase, isWpa3))
    }

    override suspend fun applyAppRestriction(
        packageName: String,
        restricted: Boolean,
    ): ActionOutcome {
        return mapEnterpriseResult(enterpriseController.setAppRestricted(packageName, restricted))
    }

    override suspend fun applyScreenLockPolicy(level: ScreenLockPolicyLevel): ActionOutcome {
        return mapEnterpriseResult(enterpriseController.applyScreenLockPolicy(level))
    }

    override suspend fun setCameraRestriction(disabled: Boolean): ActionOutcome {
        return mapEnterpriseResult(enterpriseController.setCameraRestriction(disabled))
    }

    override suspend fun setUsbTransferRestriction(disabled: Boolean): ActionOutcome {
        return mapEnterpriseResult(enterpriseController.setUsbTransferRestriction(disabled))
    }

    override suspend fun wipeManagedDeviceIfSupported(): ActionOutcome {
        return mapEnterpriseResult(enterpriseController.wipeManagedDevice())
    }

    override fun notifyHighImpactCommand(commandType: AllowedCommandType, summary: String) {
        notificationHelper.notifyCommandAlert(commandType, summary)
    }

    private fun mapEnterpriseResult(result: EnterpriseActionResult): ActionOutcome = when (result) {
        is EnterpriseActionResult.Applied -> ActionOutcome(CommandExecutionStatus.EXECUTED, result.message)
        is EnterpriseActionResult.NotSupported -> ActionOutcome(CommandExecutionStatus.UNSUPPORTED, result.message)
        is EnterpriseActionResult.ValidationRejected -> ActionOutcome(CommandExecutionStatus.FAILED, result.message)
    }
}
