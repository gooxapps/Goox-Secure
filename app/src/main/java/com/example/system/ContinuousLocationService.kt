package com.example.system

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.GooxCompanionApp
import com.example.security.RedactingLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Documented foreground-service location pattern for optional user-enabled continuous location mode.
 * Always displays an ongoing, visible notification with an explicit "Stop Sharing" action.
 */
class ContinuousLocationService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollingJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            val container = (application as? GooxCompanionApp)?.container
            serviceScope.launch {
                container?.repository?.setContinuousLocationEnabled(false)
                stopSelf()
            }
            return START_NOT_STICKY
        }

        val container = (application as? GooxCompanionApp)?.container
        if (container == null || !container.telemetryCollector.hasAnyLocationPermission()) {
            RedactingLogger.w(TAG, "Cannot start continuous location without granted location permission")
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = container.notificationHelper.buildContinuousLocationNotification()
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        } else {
            0
        }

        runCatching {
            ServiceCompat.startForeground(
                this,
                NotificationHelper.LOCATION_NOTIFICATION_ID,
                notification,
                fgsType,
            )
        }.onFailure {
            RedactingLogger.e(TAG, "Failed to enter foreground location state", it.javaClass.simpleName)
            stopSelf()
            return START_NOT_STICKY
        }

        pollingJob?.cancel()
        pollingJob = serviceScope.launch {
            while (isActive) {
                container.repository.captureAndQueuePermittedTelemetry(includeLocation = true)
                delay(LOCATION_INTERVAL_MS)
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        pollingJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ContinuousLocationSvc"
        const val ACTION_START = "com.example.action.START_CONTINUOUS_LOCATION"
        const val ACTION_STOP = "com.example.action.STOP_CONTINUOUS_LOCATION"
        private const val LOCATION_INTERVAL_MS = 5 * 60 * 1000L

        fun start(context: Context) {
            val intent = Intent(context, ContinuousLocationService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ContinuousLocationService::class.java))
        }
    }
}
