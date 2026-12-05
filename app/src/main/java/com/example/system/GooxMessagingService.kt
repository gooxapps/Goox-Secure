package com.example.system

import com.example.GooxCompanionApp
import com.example.security.RedactingLogger
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Firebase Cloud Messaging transport used strictly as a wake-up/notification hint.
 * NEVER executes commands directly from push payloads; always schedules an authenticated HTTPS
 * fetch of pending commands through WorkManager.
 */
class GooxMessagingService : FirebaseMessagingService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        RedactingLogger.i(TAG, "Received refreshed FCM wake-up transport token")
        val container = (application as? GooxCompanionApp)?.container ?: return
        scope.launch {
            container.repository.registerPushTokenIfLinked(token)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val hintType = message.data["type"]?.uppercase() ?: "COMMAND_HINT"
        RedactingLogger.i(TAG, "Received push wake-up hint: $hintType")
        val container = (application as? GooxCompanionApp)?.container ?: return

        // Strictly treat FCM messages as wake-up hints; fetch authoritative commands over HTTPS.
        when (hintType) {
            "SYNC_HINT" -> container.workScheduler.enqueueImmediateSync()
            else -> container.workScheduler.enqueueCommandFetch()
        }
    }

    companion object {
        private const val TAG = "GooxMessagingService"
    }
}
