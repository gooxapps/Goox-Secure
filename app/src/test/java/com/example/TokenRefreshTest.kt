package com.example

import com.example.config.AppConfig
import com.example.data.api.NetworkModule
import com.example.security.InMemoryTokenStore
import com.example.security.SessionCredentials
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TokenRefreshTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `refreshes expired token on 401 and retries original authenticated request`() = runTest {
        val tokenStore = InMemoryTokenStore(
            SessionCredentials(
                accessToken = "expired_access_token",
                refreshToken = "valid_refresh_token",
                accessTokenExpiresAtEpochMs = 1_000L,
                deviceId = "dev_101",
                accountId = "acct_01",
                accountEmail = "alex@example.com",
                accountName = "Alex Rivera",
                deviceName = "Pixel 9",
                linkedAtEpochMs = 500L,
            ),
        )
        var sessionExpiredCalled = false

        // 1) Initial request returns 401 Unauthorized
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"code":"TOKEN_EXPIRED","message":"Expired"}"""))
        // 2) Refresh endpoint issues fresh tokens
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"accessToken":"fresh_access_token","refreshToken":"fresh_refresh_token","expiresInSeconds":3600}""",
            ),
        )
        // 3) Retried status request succeeds with new Bearer token
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"deviceId":"dev_101","accountId":"acct_01","accountEmail":"alex@example.com","deviceName":"Pixel 9","lastSyncedAtEpochMs":2000,"serverStatus":"ACTIVE"}""",
            ),
        )

        val api = NetworkModule.createApiService(
            config = AppConfig(
                apiBaseUrl = server.url("/").toString(),
                isDebugBuild = true,
                requireHttps = false,
            ),
            tokenStore = tokenStore,
            onSessionExpired = { sessionExpiredCalled = true },
        )

        val response = api.getDeviceStatus("dev_101")
        assertTrue(response.isSuccessful)
        assertEquals("dev_101", response.body()?.deviceId)
        assertEquals("fresh_access_token", tokenStore.getSession()?.accessToken)
        assertEquals("fresh_refresh_token", tokenStore.getSession()?.refreshToken)
        assertEquals(false, sessionExpiredCalled)

        val firstReq = server.takeRequest()
        assertEquals("Bearer expired_access_token", firstReq.getHeader("Authorization"))
        val refreshReq = server.takeRequest()
        assertEquals("/v1/auth/refresh", refreshReq.path)
        val retryReq = server.takeRequest()
        assertEquals("Bearer fresh_access_token", retryReq.getHeader("Authorization"))
    }

    @Test
    fun `clears local session when refresh token is rejected`() = runTest {
        val tokenStore = InMemoryTokenStore(
            SessionCredentials(
                accessToken = "expired_access_token",
                refreshToken = "revoked_refresh_token",
                accessTokenExpiresAtEpochMs = 1_000L,
                deviceId = "dev_101",
                accountId = "acct_01",
                accountEmail = "alex@example.com",
                accountName = "Alex Rivera",
                deviceName = "Pixel 9",
                linkedAtEpochMs = 500L,
            ),
        )
        var sessionExpiredCalled = false

        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(401))

        val api = NetworkModule.createApiService(
            config = AppConfig(
                apiBaseUrl = server.url("/").toString(),
                isDebugBuild = true,
                requireHttps = false,
            ),
            tokenStore = tokenStore,
            onSessionExpired = { sessionExpiredCalled = true },
        )

        val response = api.getDeviceStatus("dev_101")
        assertEquals(401, response.code())
        assertTrue(sessionExpiredCalled)
        assertNull(tokenStore.getSession())
    }
}
