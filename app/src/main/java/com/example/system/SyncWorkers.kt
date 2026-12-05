package com.example.system

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.GooxCompanionApp
import com.example.data.repository.SyncOutcome
import com.example.security.RedactingLogger
import java.util.concurrent.TimeUnit

class SyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as? GooxCompanionApp)?.container
            ?: return Result.failure()

        return when (container.repository.flushOfflineQueues()) {
            SyncOutcome.SUCCESS -> Result.success()
            SyncOutcome.RETRYABLE_FAILURE -> {
                RedactingLogger.w(TAG, "SyncWorker encountered transient error; scheduling retry")
                Result.retry()
            }
            SyncOutcome.AUTH_EXPIRED, SyncOutcome.NOT_LINKED -> Result.success()
        }
    }

    companion object {
        private const val TAG = "SyncWorker"
    }
}

class CommandFetchWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as? GooxCompanionApp)?.container
            ?: return Result.failure()

        return when (container.repository.fetchAndProcessPendingCommands()) {
            SyncOutcome.SUCCESS -> Result.success()
            SyncOutcome.RETRYABLE_FAILURE -> Result.retry()
            SyncOutcome.AUTH_EXPIRED, SyncOutcome.NOT_LINKED -> Result.success()
        }
    }
}

interface SyncWorkScheduler {
    fun enqueueImmediateSync()
    fun enqueueCommandFetch()
    fun schedulePeriodicSync()
    fun cancelAllWork()
}

class WorkManagerSyncScheduler(private val context: Context) : SyncWorkScheduler {

    private val connectedConstraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    override fun enqueueImmediateSync() {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(connectedConstraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        runCatching {
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_IMMEDIATE_SYNC,
                ExistingWorkPolicy.KEEP,
                request,
            )
        }
    }

    override fun enqueueCommandFetch() {
        val request = OneTimeWorkRequestBuilder<CommandFetchWorker>()
            .setConstraints(connectedConstraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 20, TimeUnit.SECONDS)
            .build()

        runCatching {
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_COMMAND_FETCH,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }

    override fun schedulePeriodicSync() {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(connectedConstraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()

        runCatching {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_SYNC,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }

    override fun cancelAllWork() {
        runCatching {
            val wm = WorkManager.getInstance(context)
            wm.cancelUniqueWork(UNIQUE_IMMEDIATE_SYNC)
            wm.cancelUniqueWork(UNIQUE_COMMAND_FETCH)
            wm.cancelUniqueWork(UNIQUE_PERIODIC_SYNC)
        }
    }

    companion object {
        private const val UNIQUE_IMMEDIATE_SYNC = "goox_immediate_sync"
        private const val UNIQUE_COMMAND_FETCH = "goox_command_fetch"
        private const val UNIQUE_PERIODIC_SYNC = "goox_periodic_sync"
    }
}
