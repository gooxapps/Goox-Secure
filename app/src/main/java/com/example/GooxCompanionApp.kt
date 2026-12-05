package com.example

import android.app.Application
import android.content.Context
import com.example.config.AppConfig
import com.example.data.api.GooxApiService
import com.example.data.api.NetworkModule
import com.example.data.local.EncryptedOfflineQueue
import com.example.data.local.GooxLocalDatabase
import com.example.data.local.UserPreferencesStore
import com.example.data.repository.CompanionRepository
import com.example.data.repository.DefaultCompanionRepository
import com.example.enterprise.AndroidEnterprisePolicyController
import com.example.enterprise.EnterprisePolicyController
import com.example.security.CryptoProvider
import com.example.security.JvmAesGcmCryptoProvider
import com.example.security.KeystoreCryptoManager
import com.example.security.RedactingLogger
import com.example.security.SecureTokenStore
import com.example.security.TokenStore
import com.example.system.DeviceTelemetryCollector
import com.example.system.NotificationHelper
import com.example.system.SyncWorkScheduler
import com.example.system.WorkManagerSyncScheduler
import com.squareup.moshi.Moshi
import java.security.KeyStore

class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val appConfig: AppConfig = AppConfig()
    val moshi: Moshi = NetworkModule.createMoshi()

    val cryptoProvider: CryptoProvider by lazy {
        val hasAndroidKeyStore = runCatching {
            KeyStore.getInstance("AndroidKeyStore") != null
        }.getOrDefault(false)
        if (hasAndroidKeyStore) {
            KeystoreCryptoManager()
        } else {
            // Only reached under JVM/Robolectric test hosts without AndroidKeyStore hardware provider.
            RedactingLogger.w(TAG, "AndroidKeyStore unavailable in current runtime; using JVM AES-GCM provider")
            JvmAesGcmCryptoProvider()
        }
    }

    val tokenStore: TokenStore by lazy {
        SecureTokenStore(appContext, cryptoProvider, moshi)
    }

    val localDatabase: GooxLocalDatabase by lazy {
        GooxLocalDatabase.create(appContext)
    }

    val offlineQueue: EncryptedOfflineQueue by lazy {
        EncryptedOfflineQueue(
            queueDao = localDatabase.queueDao(),
            cryptoProvider = cryptoProvider,
            moshi = moshi,
        )
    }

    val preferencesStore: UserPreferencesStore by lazy {
        UserPreferencesStore(appContext, moshi)
    }

    val telemetryCollector: DeviceTelemetryCollector by lazy {
        DeviceTelemetryCollector(appContext, appConfig)
    }

    val enterpriseController: EnterprisePolicyController by lazy {
        AndroidEnterprisePolicyController(appContext)
    }

    val notificationHelper: NotificationHelper by lazy {
        NotificationHelper(appContext).apply { ensureChannels() }
    }

    val workScheduler: SyncWorkScheduler by lazy {
        WorkManagerSyncScheduler(appContext)
    }

    val apiService: GooxApiService by lazy {
        NetworkModule.createApiService(
            config = appConfig,
            tokenStore = tokenStore,
            moshi = moshi,
            baseUrlProvider = { preferencesStore.getServerUrlSync(appConfig.apiBaseUrl) },
            onSessionExpired = {
                repository.handleSessionExpiredFromInterceptor()
            },
        )
    }

    val repository: CompanionRepository by lazy {
        DefaultCompanionRepository(
            context = appContext,
            appConfig = appConfig,
            apiService = apiService,
            moshi = moshi,
            tokenStore = tokenStore,
            preferencesStore = preferencesStore,
            offlineQueue = offlineQueue,
            telemetryCollector = telemetryCollector,
            enterpriseController = enterpriseController,
            notificationHelper = notificationHelper,
            workScheduler = workScheduler,
        )
    }

    companion object {
        private const val TAG = "AppContainer"
    }
}

class GooxCompanionApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.notificationHelper.ensureChannels()
    }
}
