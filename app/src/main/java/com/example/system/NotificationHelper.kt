package com.example.system

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.domain.AllowedCommandType
import com.example.security.RedactingLogger

class NotificationHelper(private val context: Context) {

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val locationChannel = NotificationChannel(
            CHANNEL_LOCATION_SERVICE,
            context.getString(R.string.notif_channel_location_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notif_channel_location_desc)
            setShowBadge(false)
        }

        val commandChannel = NotificationChannel(
            CHANNEL_COMMAND_ALERTS,
            context.getString(R.string.notif_channel_commands_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.notif_channel_commands_desc)
        }

        manager.createNotificationChannel(locationChannel)
        manager.createNotificationChannel(commandChannel)
    }

    fun buildContinuousLocationNotification(): Notification {
        ensureChannels()
        val openAppIntent = PendingIntent.getActivity(
            context,
            100,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = PendingIntent.getService(
            context,
            101,
            Intent(context, ContinuousLocationService::class.java).apply {
                action = ContinuousLocationService.ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(context, CHANNEL_LOCATION_SERVICE)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.notif_location_active_title))
            .setContentText(context.getString(R.string.notif_location_active_body))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openAppIntent)
            .addAction(
                0,
                context.getString(R.string.notif_location_stop_action),
                stopIntent,
            )
            .build()
    }

    fun notifyCommandAlert(commandType: AllowedCommandType, summary: String) {
        ensureChannels()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            RedactingLogger.i(TAG, "Skipped notification for ${commandType.name} (POST_NOTIFICATIONS declined)")
            return
        }

        val openAppIntent = PendingIntent.getActivity(
            context,
            200 + commandType.ordinal,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_COMMAND_ALERTS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("GOOX Secure: ${commandType.name.replace('_', ' ')}")
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(
                COMMAND_NOTIFICATION_BASE_ID + commandType.ordinal,
                notification,
            )
        }
    }

    fun playDeviceRingAlert(): Boolean {
        return runCatching {
            val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val ringtone = RingtoneManager.getRingtone(context, ringtoneUri)
            ringtone?.play()
            ringtone != null
        }.getOrDefault(false)
    }

    companion object {
        private const val TAG = "NotificationHelper"
        const val CHANNEL_LOCATION_SERVICE = "goox_location_service"
        const val CHANNEL_COMMAND_ALERTS = "goox_command_alerts"
        const val LOCATION_NOTIFICATION_ID = 4101
        private const val COMMAND_NOTIFICATION_BASE_ID = 4200
    }
}
