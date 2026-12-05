package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.config.AppConfig
import com.example.data.api.ApiResult
import com.example.data.api.NetworkModule
import com.example.data.local.EncryptedOfflineQueue
import com.example.data.local.GooxLocalDatabase
import com.example.data.local.UserPreferencesStore
import com.example.data.repository.DefaultCompanionRepository
import com.example.data.repository.OperationFeedback
import com.example.data.repository.SyncOutcome
import com.example.domain.ConsentState
import com.example.domain.EnterpriseRole
import com.example.domain.LocationPrecision
import com.example.domain.ScreenLockPolicyLevel
import com.example.enterprise.EnterpriseActionResult
import com.example.enterprise.EnterpriseDeviceCapabilities
import com.example.enterprise.EnterprisePolicyController
import com.example.security.InMemoryTokenStore
import com.example.security.JvmAesGcmCryptoProvider
import com.example.system.DeviceTelemetryCollector
import com.example.system.NotificationHelper
import com.example.system.SyncWorkScheduler
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackendApiContractTest {

    private lateinit var server: MockWebServer
    private lateinit var db: GooxLocalDatabase
    private lateinit var tokenStore: InMemoryTokenStore
    private lateinit var preferencesStore: UserPreferencesStore
    private lateinit var offlineQueue: EncryptedOfflineQueue
    private lateinit var repository: DefaultCompanionRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()

        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION,
        )

        // Mark network online & WiFi in Robolectric shadow
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork
        if (activeNetwork != null) {
            val nc = ShadowNetworkCapabilities.newInstance()
            Shadows.shadowOf(nc).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            Shadows.shadowOf(nc).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            Shadows.shadowOf(cm).setNetworkCapabilities(activeNetwork, nc)
        }

        // Seed real LocationManager last known GPS location in Robolectric shadow
        val lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val fakeFix = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 51.5074
            longitude = -0.1278
            accuracy = 12.0f
            time = System.currentTimeMillis()
        }
        Shadows.shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        Shadows.shadowOf(lm).setLastKnownLocation(LocationManager.GPS_PROVIDER, fakeFix)

        db = Room.inMemoryDatabaseBuilder(app, GooxLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val moshi = NetworkModule.createMoshi()
        tokenStore = InMemoryTokenStore()
        preferencesStore = UserPreferencesStore(app, moshi)
        offlineQueue = EncryptedOfflineQueue(
            queueDao = db.queueDao(),
            cryptoProvider = JvmAesGcmCryptoProvider(),
            moshi = moshi,
        )

        val config = AppConfig(
            apiBaseUrl = "https://placeholder.gooxsecure.example.com/",
            privacyPolicyUrl = "https://placeholder.gooxsecure.example.com/privacy",
            supportUrl = "https://placeholder.gooxsecure.example.com/support",
            appVersionName = "2.4.1",
            isDebugBuild = true,
            requireHttps = true,
        )

        val apiService = NetworkModule.createApiService(
            config = config,
            tokenStore = tokenStore,
            moshi = moshi,
            baseUrlProvider = { preferencesStore.getServerUrlSync(config.apiBaseUrl) },
        )

        val telemetryCollector = DeviceTelemetryCollector(app, config)

        val enterpriseController = object : EnterprisePolicyController {
            override fun detectEnterpriseRole(): EnterpriseRole = EnterpriseRole.UNENROLLED
            override fun inspectCapabilities() = EnterpriseDeviceCapabilities(
                role = EnterpriseRole.UNENROLLED,
                cameraRestricted = false,
                usbTransferRestricted = false,
                supportsScreenLockPolicy = false,
                supportsCameraRestriction = false,
                supportsUsbRestriction = false,
                supportsAppRestrictions = false,
                supportsManagedWifi = false,
                supportsRemoteLock = false,
                supportsManagedWipe = false,
            )
            override fun buildWorkProfileProvisioningIntent(organizationName: String): Intent? = null
            override fun applyScreenLockPolicy(level: ScreenLockPolicyLevel) =
                EnterpriseActionResult.NotSupported("Not supported")
            override fun setCameraRestriction(disabled: Boolean) =
                EnterpriseActionResult.NotSupported("Not supported")
            override fun setUsbTransferRestriction(disabled: Boolean) =
                EnterpriseActionResult.NotSupported("Not supported")
            override fun setAppRestricted(packageName: String, restricted: Boolean) =
                EnterpriseActionResult.NotSupported("Not supported")
            override fun configureManagedWifi(ssid: String, passphrase: String?, isWpa3: Boolean) =
                EnterpriseActionResult.NotSupported("Not supported")
            override fun lockManagedDevice() =
                EnterpriseActionResult.NotSupported("Not supported")
            override fun wipeManagedDevice() =
                EnterpriseActionResult.NotSupported("Not supported")
        }

        val noOpWorkScheduler = object : SyncWorkScheduler {
            override fun enqueueImmediateSync() {}
            override fun enqueueCommandFetch() {}
            override fun schedulePeriodicSync() {}
            override fun cancelAllWork() {}
        }

        repository = DefaultCompanionRepository(
            context = app,
            appConfig = config,
            apiService = apiService,
            moshi = moshi,
            tokenStore = tokenStore,
            preferencesStore = preferencesStore,
            offlineQueue = offlineQueue,
            telemetryCollector = telemetryCollector,
            enterpriseController = enterpriseController,
            notificationHelper = NotificationHelper(app),
            workScheduler = noOpWorkScheduler,
            clock = { 1_700_000_000_000L },
        )
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
    }

    @Test
    fun `health check hits editable server url over HTTP for local testing`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"ok":true,"service":"goox-secure-api"}"""),
        )

        val localUrl = server.url("/").toString().removeSuffix("/")
        val feedback = repository.testServerConnection(localUrl)
        assertTrue(feedback is OperationFeedback.Info)
        assertTrue((feedback as OperationFeedback.Info).message.contains("goox-secure-api"))

        val recorded = server.takeRequest()
        assertEquals("GET", recorded.method)
        assertEquals("/v1/health", recorded.path)
        assertNull(recorded.getHeader("Authorization"))
    }

    @Test
    fun `manual and QR pairing claim endpoints send exact contract and persist direct deviceToken`() = runTest {
        repository.updateServerUrl(server.url("/").toString())

        // 1) Manual code -> POST /v1/pairing-sessions/claim
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"success":true,"deviceId":"1","deviceToken":"dev_manual_tok"}"""),
        )
        val manualResult = repository.claimPairingCode("GX-123-456", "My Pixel")
        assertTrue(manualResult is ApiResult.Success)
        val manualReq = server.takeRequest()
        assertEquals("POST", manualReq.method)
        assertEquals("/v1/pairing-sessions/claim", manualReq.path)
        assertNull(manualReq.getHeader("Authorization"))
        val manualJson = JSONObject(manualReq.body.readUtf8())
        assertEquals("GX-123-456", manualJson.getString("code"))
        assertEquals("My Pixel", manualJson.getString("deviceName"))
        assertEquals("2.4.1", manualJson.getString("appVersion"))
        val categories = manualJson.getJSONArray("consentedCategories").toString()
        assertTrue(categories.contains("BATTERY_TELEMETRY"))
        assertFalse(categories.contains("LOCATION"))

        // 2) JSON QR code -> POST /v1/pairing-sessions/{pairingSessionId}/claim
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"success":true,"deviceId":"7","deviceToken":"dev_qr_tok"}"""),
        )
        val qrResult = repository.claimPairingCode(
            rawInput = """{"pairingSessionId":"ps_42","code":"GX-999-000","expiresAt":"2026-12-05T00:00:00Z"}""",
            deviceName = "My Pixel",
        )
        assertTrue(qrResult is ApiResult.Success)
        val pending = (qrResult as ApiResult.Success).data
        assertEquals("7", pending.directDeviceId)
        assertEquals("dev_qr_tok", pending.directDeviceToken)

        val qrReq = server.takeRequest()
        assertEquals("POST", qrReq.method)
        assertEquals("/v1/pairing-sessions/ps_42/claim", qrReq.path)

        // Confirm link stores deviceId & deviceToken in TokenStore without second confirm call
        val confirmResult = repository.confirmDeviceLink(pending)
        assertTrue(confirmResult is ApiResult.Success)
        assertEquals("7", tokenStore.getSession()?.deviceId)
        assertEquals("dev_qr_tok", tokenStore.getSession()?.accessToken)
    }

    @Test
    fun `telemetry upload sends HEALTH and LOCATION payloads and clears pairing state on 403 DEVICE_REVOKED`() = runTest {
        repository.updateServerUrl(server.url("/").toString())

        // Pair & confirm first
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"success":true,"deviceId":"1","deviceToken":"dev_live_tok"}"""),
        )
        val claimed = (repository.claimPairingCode("123456", "Field Phone") as ApiResult.Success).data
        server.takeRequest() // consume claim request

        preferencesStore.saveConsentState(
            ConsentState(
                deviceHealthEnabled = true,
                locationEnabled = true,
                locationPrecision = LocationPrecision.PRECISE,
                securityEventsEnabled = true,
            ),
        )

        // Mock responses for flushOfflineQueues(): HEALTH + LOCATION + optional audit-events (404)
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))
        server.enqueue(MockResponse().setResponseCode(404))
        repository.confirmDeviceLink(claimed)

        val syncOutcome = repository.flushOfflineQueues()
        assertEquals(SyncOutcome.SUCCESS, syncOutcome)

        val healthReq = server.takeRequest()
        assertEquals("/v1/devices/1/telemetry", healthReq.path)
        assertEquals("Bearer dev_live_tok", healthReq.getHeader("Authorization"))
        val healthJson = JSONObject(healthReq.body.readUtf8())
        assertEquals("HEALTH", healthJson.getString("type"))
        val healthPayload = healthJson.getJSONObject("payload")
        assertTrue(healthPayload.has("batteryLevel"))
        assertTrue(healthPayload.has("isCharging"))
        assertEquals("WiFi", healthPayload.getString("networkType"))
        assertTrue(healthPayload.has("storageUsage"))
        assertTrue(healthPayload.has("ramUsage"))

        val locReq = server.takeRequest()
        assertEquals("/v1/devices/1/telemetry", locReq.path)
        assertEquals("Bearer dev_live_tok", locReq.getHeader("Authorization"))
        val locJson = JSONObject(locReq.body.readUtf8())
        assertEquals("LOCATION", locJson.getString("type"))
        val locPayload = locJson.getJSONObject("payload")
        assertEquals(51.5074, locPayload.getDouble("latitude"), 0.0001)
        assertEquals(-0.1278, locPayload.getDouble("longitude"), 0.0001)

        // Drain optional audit request
        server.takeRequest()

        // Command polling array -> RING_DEVICE -> acknowledge COMPLETED
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""[{"id":"cmd_55","type":"RING_DEVICE"}]"""),
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))

        val cmdOutcome = repository.fetchAndProcessPendingCommands()
        assertEquals(SyncOutcome.SUCCESS, cmdOutcome)

        val pollReq = server.takeRequest()
        assertEquals("GET", pollReq.method)
        assertEquals("/v1/devices/1/commands", pollReq.path)
        assertEquals("Bearer dev_live_tok", pollReq.getHeader("Authorization"))

        val ackReq = server.takeRequest()
        assertEquals("POST", ackReq.method)
        assertEquals("/v1/devices/1/commands/cmd_55/acknowledge", ackReq.path)
        val ackJson = JSONObject(ackReq.body.readUtf8())
        assertEquals("COMPLETED", ackJson.getString("status"))
        assertTrue(ackJson.getString("result").isNotBlank())

        // Verify 403 DEVICE_REVOKED clears local pairing state so user can re-pair
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setBody("""{"error":"DEVICE_REVOKED","message":"Revoked by owner"}"""),
        )
        val revokedOutcome = repository.fetchAndProcessPendingCommands()
        assertEquals(SyncOutcome.AUTH_EXPIRED, revokedOutcome)
        assertNull(tokenStore.getSession())
        assertNull(repository.sessionFlow.value)
    }
}
