package com.example.enterprise

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.example.MainActivity
import com.example.security.RedactingLogger

/**
 * Documented Android Enterprise DeviceAdminReceiver.
 * Activated ONLY through official Android Enterprise provisioning (Work Profile or Company-Owned
 * Device Owner enrollment). Never attempts stealth enrollment or uninstall prevention.
 */
class GooxDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        RedactingLogger.i(TAG, "Enterprise DPC admin receiver enabled via documented Android provisioning")
    }

    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        super.onProfileProvisioningComplete(context, intent)
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return
        val admin = getComponentName(context)
        runCatching {
            dpm.setProfileName(admin, "GOOX Secure Work")
            dpm.setProfileEnabled(admin)
        }
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(launchIntent) }
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        RedactingLogger.i(TAG, "Enterprise DPC admin receiver disabled by user or administrator")
    }

    companion object {
        private const val TAG = "GooxDeviceAdminReceiver"

        fun getComponentName(context: Context): ComponentName {
            return ComponentName(context.applicationContext, GooxDeviceAdminReceiver::class.java)
        }
    }
}
