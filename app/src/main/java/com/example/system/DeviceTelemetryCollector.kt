package com.example.system

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.core.content.ContextCompat
import java.util.Locale
import com.example.config.AppConfig
import com.example.data.api.DeviceMetadataDto
import com.example.domain.DeviceHealthSnapshot
import com.example.domain.EnterpriseRole
import com.example.domain.InstalledAppSummary
import com.example.domain.LocationPrecision
import com.example.domain.LocationReading
import com.example.domain.ManagementMode

class DeviceTelemetryCollector(
    private val context: Context,
    private val appConfig: AppConfig,
) {

    fun hasCoarseLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasFineLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasAnyLocationPermission(): Boolean = hasCoarseLocationPermission() || hasFineLocationPermission()

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isNetworkConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun captureNetworkType(): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "Offline"
        val network = cm.activeNetwork ?: return "Offline"
        val caps = cm.getNetworkCapabilities(network) ?: return "Offline"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> "Connected"
            else -> "Offline"
        }
    }

    fun captureStorageUsage(): String = runCatching {
        val stat = StatFs(Environment.getDataDirectory().path)
        val totalBytes = stat.totalBytes
        val availBytes = stat.availableBytes
        val usedBytes = (totalBytes - availBytes).coerceAtLeast(0L)
        val usedGb = usedBytes / 1_073_741_824.0
        val totalGb = totalBytes / 1_073_741_824.0
        String.format(Locale.US, "%.1f GB / %.1f GB", usedGb, totalGb)
    }.getOrDefault("Unavailable")

    fun captureRamUsage(): String = runCatching {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return@runCatching "Unavailable"
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val usedBytes = (info.totalMem - info.availMem).coerceAtLeast(0L)
        val usedGb = usedBytes / 1_073_741_824.0
        val totalGb = info.totalMem / 1_073_741_824.0
        String.format(Locale.US, "%.1f GB / %.1f GB", usedGb, totalGb)
    }.getOrDefault("Unavailable")

    fun captureDeviceHealth(): DeviceHealthSnapshot {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPercent = if (level >= 0 && scale > 0) {
            ((level * 100f) / scale).toInt().coerceIn(0, 100)
        } else {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100) ?: 0
        }

        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val model = listOfNotNull(Build.MANUFACTURER, Build.MODEL)
            .joinToString(" ")
            .trim()
            .ifBlank { "Android Device" }

        val networkType = captureNetworkType()
        return DeviceHealthSnapshot(
            batteryPercent = batteryPercent,
            isCharging = isCharging,
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            deviceModel = model,
            appVersion = appConfig.appVersionName,
            isNetworkConnected = isNetworkConnected(),
            capturedAtEpochMs = System.currentTimeMillis(),
            networkType = networkType,
            storageUsage = captureStorageUsage(),
            ramUsage = captureRamUsage(),
        )
    }

    /**
     * Captures launcher-visible installed app inventory strictly within Android's documented
     * package-visibility rules (<queries> MAIN/LAUNCHER) — never requests QUERY_ALL_PACKAGES.
     */
    fun capturePermittedAppInventory(): List<InstalledAppSummary> {
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }
        }.getOrDefault(emptyList())

        return resolved
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg)
                val version = runCatching {
                    val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getPackageInfo(pkg, 0)
                    }
                    pkgInfo.versionName ?: "unknown"
                }.getOrDefault("unknown")
                InstalledAppSummary(packageName = pkg, appLabel = label, versionName = version)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.appLabel.lowercase() }
    }

    fun buildDeviceMetadata(
        customName: String,
        mode: ManagementMode = ManagementMode.PERSONAL_COMPANION,
        enterpriseRole: EnterpriseRole = EnterpriseRole.UNENROLLED,
    ): DeviceMetadataDto {
        return DeviceMetadataDto(
            deviceName = customName.trim().ifBlank { defaultDeviceName() },
            model = Build.MODEL ?: "Unknown",
            manufacturer = Build.MANUFACTURER ?: "Unknown",
            androidVersion = Build.VERSION.RELEASE ?: "Unknown",
            sdkInt = Build.VERSION.SDK_INT,
            appVersion = appConfig.appVersionName,
            managementMode = mode.name,
            enterpriseRole = enterpriseRole.name,
        )
    }

    fun defaultDeviceName(): String {
        val mfr = Build.MANUFACTURER?.trim().orEmpty()
        val model = Build.MODEL?.trim().orEmpty()
        return when {
            model.startsWith(mfr, ignoreCase = true) && model.isNotBlank() -> model
            mfr.isNotBlank() && model.isNotBlank() -> "$mfr $model"
            model.isNotBlank() -> model
            else -> "Android Device"
        }
    }

    /**
     * Reads real last-known location from Android LocationManager respecting granted permission
     * level. Returns null cleanly if permission was declined or no provider has a fix.
     */
    @SuppressLint("MissingPermission")
    fun captureLastKnownLocation(requestedPrecision: LocationPrecision): LocationReading? {
        val hasFine = hasFineLocationPermission()
        val hasCoarse = hasCoarseLocationPermission()
        if (!hasFine && !hasCoarse) return null

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = buildList {
            if (requestedPrecision == LocationPrecision.PRECISE && hasFine) {
                add(LocationManager.GPS_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.PASSIVE_PROVIDER)
        }.distinct()

        var bestLocation: Location? = null
        for (provider in providers) {
            val candidate = runCatching {
                if (lm.isProviderEnabled(provider)) lm.getLastKnownLocation(provider) else null
            }.getOrNull()
            if (candidate != null && (bestLocation == null || candidate.time > bestLocation.time)) {
                bestLocation = candidate
            }
        }

        val loc = bestLocation ?: return null
        val useApproximate = requestedPrecision == LocationPrecision.APPROXIMATE || !hasFine
        return LocationReading(
            latitude = loc.latitude,
            longitude = loc.longitude,
            accuracyMeters = loc.accuracy,
            isApproximate = useApproximate,
            capturedAtEpochMs = if (loc.time > 0) loc.time else System.currentTimeMillis(),
        )
    }
}
