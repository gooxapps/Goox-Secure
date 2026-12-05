package com.example.enterprise

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.os.UserManager
import com.example.domain.EnterpriseRole
import com.example.domain.ScreenLockPolicyLevel
import com.example.security.RedactingLogger

sealed interface EnterpriseActionResult {
    data class Applied(val message: String) : EnterpriseActionResult
    data class NotSupported(val message: String) : EnterpriseActionResult
    data class ValidationRejected(val message: String) : EnterpriseActionResult
}

data class EnterpriseDeviceCapabilities(
    val role: EnterpriseRole,
    val cameraRestricted: Boolean,
    val usbTransferRestricted: Boolean,
    val supportsScreenLockPolicy: Boolean,
    val supportsCameraRestriction: Boolean,
    val supportsUsbRestriction: Boolean,
    val supportsAppRestrictions: Boolean,
    val supportsManagedWifi: Boolean,
    val supportsRemoteLock: Boolean,
    val supportsManagedWipe: Boolean,
)

interface EnterprisePolicyController {
    fun detectEnterpriseRole(): EnterpriseRole
    fun inspectCapabilities(): EnterpriseDeviceCapabilities
    fun buildWorkProfileProvisioningIntent(organizationName: String): Intent?
    fun applyScreenLockPolicy(level: ScreenLockPolicyLevel): EnterpriseActionResult
    fun setCameraRestriction(disabled: Boolean): EnterpriseActionResult
    fun setUsbTransferRestriction(disabled: Boolean): EnterpriseActionResult
    fun setAppRestricted(packageName: String, restricted: Boolean): EnterpriseActionResult
    fun configureManagedWifi(ssid: String, passphrase: String?, isWpa3: Boolean): EnterpriseActionResult
    fun lockManagedDevice(): EnterpriseActionResult
    fun wipeManagedDevice(): EnterpriseActionResult
}

/**
 * Real Android Enterprise DevicePolicyManager & WifiNetworkSuggestion controller.
 * Never simulates success when the device is unenrolled or when the current Android Enterprise role
 * does not support an action — always returns [EnterpriseActionResult.NotSupported] with a clear
 * "Not supported on this device" explanation.
 */
class AndroidEnterprisePolicyController(
    private val context: Context,
) : EnterprisePolicyController {

    private val dpm: DevicePolicyManager?
        get() = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager

    private val adminComponent
        get() = GooxDeviceAdminReceiver.getComponentName(context)

    override fun detectEnterpriseRole(): EnterpriseRole {
        val manager = dpm ?: return EnterpriseRole.UNENROLLED
        return runCatching {
            when {
                manager.isDeviceOwnerApp(context.packageName) -> EnterpriseRole.DEVICE_OWNER
                manager.isProfileOwnerApp(context.packageName) -> EnterpriseRole.PROFILE_OWNER
                else -> EnterpriseRole.UNENROLLED
            }
        }.getOrDefault(EnterpriseRole.UNENROLLED)
    }

    override fun inspectCapabilities(): EnterpriseDeviceCapabilities {
        val role = detectEnterpriseRole()
        val isEnrolled = role == EnterpriseRole.DEVICE_OWNER || role == EnterpriseRole.PROFILE_OWNER
        val isDeviceOwner = role == EnterpriseRole.DEVICE_OWNER
        val manager = dpm

        val cameraDisabled = if (isEnrolled && manager != null) {
            runCatching { manager.getCameraDisabled(adminComponent) }.getOrDefault(false)
        } else {
            false
        }

        val usbDisabled = if (isDeviceOwner && manager != null) {
            runCatching {
                manager.getUserRestrictions(adminComponent)
                    .getBoolean(UserManager.DISALLOW_USB_FILE_TRANSFER, false)
            }.getOrDefault(false)
        } else {
            false
        }

        val hasWifiManager = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            context.getSystemService(Context.WIFI_SERVICE) is WifiManager

        return EnterpriseDeviceCapabilities(
            role = role,
            cameraRestricted = cameraDisabled,
            usbTransferRestricted = usbDisabled,
            supportsScreenLockPolicy = isEnrolled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
            supportsCameraRestriction = isEnrolled,
            supportsUsbRestriction = isDeviceOwner,
            supportsAppRestrictions = isEnrolled,
            supportsManagedWifi = isEnrolled && hasWifiManager,
            supportsRemoteLock = isEnrolled,
            supportsManagedWipe = isEnrolled,
        )
    }

    override fun buildWorkProfileProvisioningIntent(organizationName: String): Intent? {
        if (detectEnterpriseRole() != EnterpriseRole.UNENROLLED) return null
        return Intent(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE).apply {
            putExtra(
                DevicePolicyManager.EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME,
                adminComponent,
            )
            if (organizationName.isNotBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                putExtra(DevicePolicyManager.EXTRA_PROVISIONING_DISCLAIMERS, arrayOf<android.os.Parcelable>())
            }
        }
    }

    override fun applyScreenLockPolicy(level: ScreenLockPolicyLevel): EnterpriseActionResult {
        val role = detectEnterpriseRole()
        val manager = dpm
        if (role == EnterpriseRole.UNENROLLED || manager == null) {
            return EnterpriseActionResult.NotSupported(
                "Not supported on this device. Enroll via Android Enterprise Work Profile or Device Owner to enforce screen-lock policy.",
            )
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return EnterpriseActionResult.NotSupported(
                "Not supported on this device. Required password complexity policies require Android 12 (API 31) or higher.",
            )
        }
        val complexity = when (level) {
            ScreenLockPolicyLevel.NONE -> DevicePolicyManager.PASSWORD_COMPLEXITY_NONE
            ScreenLockPolicyLevel.LOW -> DevicePolicyManager.PASSWORD_COMPLEXITY_LOW
            ScreenLockPolicyLevel.MEDIUM -> DevicePolicyManager.PASSWORD_COMPLEXITY_MEDIUM
            ScreenLockPolicyLevel.HIGH -> DevicePolicyManager.PASSWORD_COMPLEXITY_HIGH
        }
        return runCatching {
            manager.setRequiredPasswordComplexity(complexity)
            RedactingLogger.i(TAG, "Applied enterprise screen-lock complexity: ${level.name}")
            EnterpriseActionResult.Applied("Screen-lock policy set to ${level.displayLabel}.")
        }.getOrElse {
            EnterpriseActionResult.NotSupported("Not supported on this device under current Android policy role.")
        }
    }

    override fun setCameraRestriction(disabled: Boolean): EnterpriseActionResult {
        val role = detectEnterpriseRole()
        val manager = dpm
        if (role == EnterpriseRole.UNENROLLED || manager == null) {
            return EnterpriseActionResult.NotSupported(
                "Not supported on this device. Camera restriction requires Android Enterprise Device Owner or Profile Owner enrollment.",
            )
        }
        return runCatching {
            manager.setCameraDisabled(adminComponent, disabled)
            val stateLabel = if (disabled) "disabled" else "re-enabled"
            RedactingLogger.i(TAG, "Enterprise camera restriction $stateLabel")
            EnterpriseActionResult.Applied("Device camera $stateLabel by organization policy.")
        }.getOrElse {
            EnterpriseActionResult.NotSupported("Not supported on this device under current Android policy role.")
        }
    }

    override fun setUsbTransferRestriction(disabled: Boolean): EnterpriseActionResult {
        val role = detectEnterpriseRole()
        val manager = dpm
        if (role != EnterpriseRole.DEVICE_OWNER || manager == null) {
            return EnterpriseActionResult.NotSupported(
                "Not supported on this device. USB file-transfer restriction requires company-owned Device Owner enrollment.",
            )
        }
        return runCatching {
            if (disabled) {
                manager.addUserRestriction(adminComponent, UserManager.DISALLOW_USB_FILE_TRANSFER)
            } else {
                manager.clearUserRestriction(adminComponent, UserManager.DISALLOW_USB_FILE_TRANSFER)
            }
            val stateLabel = if (disabled) "restricted" else "allowed"
            RedactingLogger.i(TAG, "Enterprise USB file transfer $stateLabel")
            EnterpriseActionResult.Applied("USB file transfer $stateLabel by organization policy.")
        }.getOrElse {
            EnterpriseActionResult.NotSupported("Not supported on this device under current Android policy role.")
        }
    }

    override fun setAppRestricted(packageName: String, restricted: Boolean): EnterpriseActionResult {
        val trimmedPkg = packageName.trim()
        if (!PACKAGE_NAME_REGEX.matches(trimmedPkg)) {
            return EnterpriseActionResult.ValidationRejected("Enter a valid Android package name (e.g. com.vendor.app).")
        }
        if (trimmedPkg == context.packageName) {
            return EnterpriseActionResult.ValidationRejected("GOOX Secure cannot restrict itself.")
        }
        val role = detectEnterpriseRole()
        val manager = dpm
        if (role == EnterpriseRole.UNENROLLED || manager == null) {
            return EnterpriseActionResult.NotSupported(
                "Not supported on this device. App restrictions require Android Enterprise Device Owner or Profile Owner enrollment.",
            )
        }
        return runCatching {
            val failed = manager.setPackagesSuspended(adminComponent, arrayOf(trimmedPkg), restricted)
            if (failed.isNotEmpty()) {
                EnterpriseActionResult.NotSupported(
                    "Not supported on this device for package $trimmedPkg (not installed in managed scope or protected system package).",
                )
            } else {
                val action = if (restricted) "suspended" else "restored"
                EnterpriseActionResult.Applied("Package $trimmedPkg $action in managed scope.")
            }
        }.getOrElse {
            EnterpriseActionResult.NotSupported("Not supported on this device under current Android policy role.")
        }
    }

    override fun configureManagedWifi(
        ssid: String,
        passphrase: String?,
        isWpa3: Boolean,
    ): EnterpriseActionResult {
        val cleanSsid = ssid.trim()
        if (cleanSsid.isBlank() || cleanSsid.length > 32) {
            return EnterpriseActionResult.ValidationRejected("Wi-Fi SSID must be 1–32 characters.")
        }
        val role = detectEnterpriseRole()
        if (role == EnterpriseRole.UNENROLLED) {
            return EnterpriseActionResult.NotSupported(
                "Not supported on this device. Managed Wi-Fi policies require Android Enterprise Device Owner or Profile Owner enrollment.",
            )
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return EnterpriseActionResult.NotSupported(
                "Not supported on this device. Managed Wi-Fi suggestions require Android 10 (API 29) or higher.",
            )
        }
        val wifiManager = context.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return EnterpriseActionResult.NotSupported("Not supported on this device (Wi-Fi service unavailable).")

        return runCatching {
            val builder = WifiNetworkSuggestion.Builder().setSsid(cleanSsid)
            if (!passphrase.isNullOrEmpty()) {
                if (isWpa3) {
                    builder.setWpa3Passphrase(passphrase)
                } else {
                    builder.setWpa2Passphrase(passphrase)
                }
            }
            val status = wifiManager.addNetworkSuggestions(listOf(builder.build()))
            if (status == WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS) {
                RedactingLogger.i(TAG, "Added managed Wi-Fi suggestion")
                EnterpriseActionResult.Applied("Managed Wi-Fi profile configured for \"$cleanSsid\".")
            } else {
                EnterpriseActionResult.NotSupported(
                    "Not supported on this device (Android Wi-Fi suggestion status code $status).",
                )
            }
        }.getOrElse {
            EnterpriseActionResult.NotSupported("Not supported on this device (missing Wi-Fi suggestion capability).")
        }
    }

    override fun lockManagedDevice(): EnterpriseActionResult {
        val role = detectEnterpriseRole()
        val manager = dpm
        if (role == EnterpriseRole.UNENROLLED || manager == null) {
            return EnterpriseActionResult.NotSupported(
                "Not supported on this device. Remote lock requires Android Enterprise Device Owner or Profile Owner enrollment.",
            )
        }
        return runCatching {
            manager.lockNow()
            EnterpriseActionResult.Applied("Device locked via Android Enterprise policy.")
        }.getOrElse {
            EnterpriseActionResult.NotSupported("Not supported on this device under current Android policy role.")
        }
    }

    override fun wipeManagedDevice(): EnterpriseActionResult {
        val role = detectEnterpriseRole()
        val manager = dpm
        if (role == EnterpriseRole.UNENROLLED || manager == null) {
            return EnterpriseActionResult.NotSupported(
                "Not supported on this device. Managed-device wipe requires Android Enterprise Device Owner or Profile Owner enrollment.",
            )
        }
        return runCatching {
            manager.wipeData(0)
            val scope = if (role == EnterpriseRole.DEVICE_OWNER) "company-owned device" else "managed work profile"
            EnterpriseActionResult.Applied("Initiated documented wipe of $scope.")
        }.getOrElse {
            EnterpriseActionResult.NotSupported("Not supported on this device under current Android policy role.")
        }
    }

    companion object {
        private const val TAG = "EnterprisePolicyCtrl"
        private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
    }
}
