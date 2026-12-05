package com.example.enterprise

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import com.example.security.RedactingLogger

/**
 * Handles documented Android 12+ Enterprise provisioning intents:
 * - ACTION_GET_PROVISIONING_MODE: returns allowed provisioning mode (fully managed device or work profile).
 * - ACTION_ADMIN_POLICY_COMPLIANCE: confirms initial enterprise policy acknowledgement transparently.
 */
class EnterpriseProvisioningActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        when (intent?.action) {
            DevicePolicyManager.ACTION_GET_PROVISIONING_MODE -> {
                val allowedModes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    intent.getIntegerArrayListExtra(DevicePolicyManager.EXTRA_PROVISIONING_ALLOWED_PROVISIONING_MODES)
                } else {
                    null
                }
                val resultIntent = Intent()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val chosenMode = when {
                        allowedModes?.contains(DevicePolicyManager.PROVISIONING_MODE_FULLY_MANAGED_DEVICE) == true ->
                            DevicePolicyManager.PROVISIONING_MODE_FULLY_MANAGED_DEVICE
                        else -> DevicePolicyManager.PROVISIONING_MODE_MANAGED_PROFILE
                    }
                    resultIntent.putExtra(DevicePolicyManager.EXTRA_PROVISIONING_MODE, chosenMode)
                }
                RedactingLogger.i(TAG, "Responded to documented Android Enterprise GET_PROVISIONING_MODE")
                setResult(RESULT_OK, resultIntent)
                finish()
            }

            DevicePolicyManager.ACTION_ADMIN_POLICY_COMPLIANCE -> {
                RedactingLogger.i(TAG, "Confirmed documented Android Enterprise ADMIN_POLICY_COMPLIANCE")
                setResult(RESULT_OK)
                finish()
            }

            else -> {
                setResult(RESULT_CANCELED)
                finish()
            }
        }
    }

    companion object {
        private const val TAG = "EnterpriseProvisioning"
    }
}
