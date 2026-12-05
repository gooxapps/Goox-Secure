package com.example.data.api

import com.example.config.AppConfig
import com.example.security.RedactingLogger
import com.example.security.TokenStore
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.delay
import okhttp3.Authenticator
import okhttp3.ConnectionSpec
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

object NetworkModule {

    private const val TAG = "GooxNetwork"
    private const val HEADER_AUTH = "Authorization"
    private const val HEADER_RETRY_COUNT = "X-Goox-Auth-Retry"

    fun createMoshi(): Moshi = Moshi.Builder()
        .add(PairingClaimResponseJsonAdapter())
        .add(BackendCommandItemDtoJsonAdapter())
        .addLast(KotlinJsonAdapterFactory())
        .build()

    fun createApiService(
        config: AppConfig,
        tokenStore: TokenStore,
        moshi: Moshi = createMoshi(),
        baseUrlProvider: () -> String = { config.apiBaseUrl },
        onSessionExpired: () -> Unit = {},
    ): GooxApiService {
        val baseClientBuilder = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .hostnameVerifier { hostname, session ->
                HttpsURLConnection.getDefaultHostnameVerifier().verify(hostname, session)
            }
            .addInterceptor(DynamicBaseUrlInterceptor(baseUrlProvider))
            .addInterceptor(
                HttpsEnforcementInterceptor(
                    shouldRequireHttps = {
                        config.requireHttps &&
                            AppConfig.normalizeBaseUrl(baseUrlProvider()) == AppConfig.normalizeBaseUrl(config.apiBaseUrl)
                    },
                ),
            )
            .addInterceptor(RedactedNetworkLoggingInterceptor())
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS, ConnectionSpec.CLEARTEXT))

        // Dedicated refresh client without the Authenticator to prevent recursive 401 loops.
        val refreshClient = baseClientBuilder.build()
        val refreshService = Retrofit.Builder()
            .baseUrl(AppConfig.normalizeBaseUrl(config.apiBaseUrl))
            .client(refreshClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GooxApiService::class.java)

        val authenticatedClient = baseClientBuilder
            .addInterceptor(AuthHeaderInterceptor(tokenStore))
            .authenticator(
                TokenRefreshAuthenticator(
                    tokenStore = tokenStore,
                    refreshCall = { refreshRequest -> refreshService.refreshTokenSync(refreshRequest).execute() },
                    onSessionExpired = onSessionExpired,
                ),
            )
            .build()

        return Retrofit.Builder()
            .baseUrl(AppConfig.normalizeBaseUrl(config.apiBaseUrl))
            .client(authenticatedClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GooxApiService::class.java)
    }

    /**
     * Executes a Retrofit suspend call with structured error mapping and optional exponential backoff
     * for retryable transient network / 5xx / 429 failures.
     */
    suspend fun <T> executeApiCall(
        moshi: Moshi,
        maxAttempts: Int = 3,
        initialBackoffMs: Long = 350L,
        call: suspend () -> retrofit2.Response<T>,
    ): ApiResult<T> {
        var attempt = 0
        var backoffMs = initialBackoffMs
        val errorAdapter = moshi.adapter(ApiErrorResponse::class.java)

        while (attempt < maxAttempts) {
            attempt++
            try {
                val response = call()
                if (response.isSuccessful) {
                    val body = response.body()
                    if (body != null) {
                        return ApiResult.Success(body)
                    }
                    @Suppress("UNCHECKED_CAST")
                    return ApiResult.Success(Unit as T)
                }

                val status = response.code()
                val rawErrorBody = runCatching { response.errorBody()?.string() }.getOrNull()
                val parsedError = rawErrorBody?.let {
                    runCatching { errorAdapter.fromJson(it) }.getOrNull()
                }
                val resolvedErrorCode = parsedError?.code ?: parsedError?.error

                if (status == 401) {
                    return ApiResult.Unauthorized(
                        parsedError?.message ?: "Your session expired. Sign in or re-pair this device.",
                    )
                }

                if (status == 403 && (
                        resolvedErrorCode.equals("DEVICE_REVOKED", ignoreCase = true) ||
                            rawErrorBody?.contains("DEVICE_REVOKED", ignoreCase = true) == true
                        )
                ) {
                    return ApiResult.HttpError(
                        statusCode = 403,
                        errorCode = "DEVICE_REVOKED",
                        message = parsedError?.message ?: "This device link was revoked from the dashboard. Re-pair to continue.",
                        isRetryable = false,
                    )
                }

                val retryable = status == 408 || status == 429 || status in 500..599
                if (retryable && attempt < maxAttempts) {
                    delay(backoffMs)
                    backoffMs *= 2
                    continue
                }

                return ApiResult.HttpError(
                    statusCode = status,
                    errorCode = resolvedErrorCode,
                    message = parsedError?.message ?: "Server returned HTTP $status.",
                    isRetryable = retryable,
                )
            } catch (ioe: IOException) {
                if (attempt < maxAttempts) {
                    delay(backoffMs)
                    backoffMs *= 2
                    continue
                }
                RedactingLogger.w(TAG, "Network I/O error after $attempt attempt(s): ${ioe.javaClass.simpleName}")
                return ApiResult.NetworkError(
                    message = "Unable to reach the GOOX Secure API server. Check the Server URL and connection.",
                    isRetryable = true,
                )
            } catch (e: Exception) {
                RedactingLogger.e(TAG, "Unexpected API error", e.javaClass.simpleName)
                return ApiResult.ValidationError("Unexpected response from server.")
            }
        }
        return ApiResult.NetworkError("Request timed out after retries.")
    }

    internal class DynamicBaseUrlInterceptor(
        private val baseUrlProvider: () -> String,
    ) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val targetBase = AppConfig.normalizeBaseUrl(baseUrlProvider()).toHttpUrlOrNull()
                ?: return chain.proceed(request)

            val originalUrl = request.url
            val baseSegments = targetBase.pathSegments.filter { it.isNotEmpty() }
            val originalSegments = originalUrl.pathSegments

            val newUrlBuilder = originalUrl.newBuilder()
                .scheme(targetBase.scheme)
                .host(targetBase.host)
                .port(targetBase.port)

            if (baseSegments.isNotEmpty()) {
                val combined = (baseSegments + originalSegments).filter { it.isNotEmpty() }
                for (i in originalSegments.indices.reversed()) {
                    newUrlBuilder.removePathSegment(i)
                }
                combined.forEach { segment ->
                    newUrlBuilder.addPathSegment(segment)
                }
            }

            return chain.proceed(
                request.newBuilder()
                    .url(newUrlBuilder.build())
                    .build(),
            )
        }
    }

    internal class HttpsEnforcementInterceptor(
        private val shouldRequireHttps: () -> Boolean,
    ) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            if (shouldRequireHttps() && !request.url.isHttps) {
                throw IOException("Blocked insecure non-HTTPS request to ${request.url.host}")
            }
            return chain.proceed(request)
        }
    }

    internal class AuthHeaderInterceptor(
        private val tokenStore: TokenStore,
    ) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val path = request.url.encodedPath
            val isUnauthenticatedRoute = path.contains("/v1/health") ||
                path.contains("/v1/auth/sign-in") ||
                path.contains("/v1/auth/refresh") ||
                path.contains("/v1/pairing-sessions/")

            if (isUnauthenticatedRoute || request.header(HEADER_AUTH) != null) {
                return chain.proceed(request)
            }

            val token = tokenStore.getSession()?.accessToken
            val updated = if (!token.isNullOrBlank()) {
                request.newBuilder()
                    .header(HEADER_AUTH, "Bearer $token")
                    .header("Accept", "application/json")
                    .build()
            } else {
                request
            }
            return chain.proceed(updated)
        }
    }

    internal class RedactedNetworkLoggingInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val startNs = System.nanoTime()
            return try {
                val response = chain.proceed(request)
                val durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)
                // Strictly log method, path (without query params), status code, and timing only.
                RedactingLogger.i(
                    TAG,
                    "${request.method} ${request.url.encodedPath} -> ${response.code} (${durationMs}ms)",
                )
                response
            } catch (e: IOException) {
                RedactingLogger.w(
                    TAG,
                    "${request.method} ${request.url.encodedPath} failed: ${e.javaClass.simpleName}",
                )
                throw e
            }
        }
    }

    /**
     * Thread-safe OkHttp Authenticator that refreshes expired access tokens once on HTTP 401.
     * For single-deviceToken backends (where refreshToken is blank), clears local session cleanly.
     */
    class TokenRefreshAuthenticator(
        private val tokenStore: TokenStore,
        private val refreshCall: (RefreshTokenRequest) -> retrofit2.Response<AuthTokenResponse>,
        private val onSessionExpired: () -> Unit,
        private val clock: () -> Long = { System.currentTimeMillis() },
    ) : Authenticator {

        private val refreshLock = Any()

        override fun authenticate(route: Route?, response: Response): Request? {
            val originalRequest = response.request
            if (originalRequest.header(HEADER_RETRY_COUNT) != null) {
                return null
            }
            if (originalRequest.url.encodedPath.contains("/v1/auth/")) {
                return null
            }

            val failedAuthHeader = originalRequest.header(HEADER_AUTH)

            synchronized(refreshLock) {
                val currentSession = tokenStore.getSession() ?: return null
                if (currentSession.refreshToken.isBlank()) {
                    RedactingLogger.w(TAG, "Device token rejected with 401; clearing local pairing state")
                    tokenStore.clearSession()
                    onSessionExpired()
                    return null
                }

                val currentHeader = "Bearer ${currentSession.accessToken}"

                // Another concurrent request already refreshed the token.
                if (failedAuthHeader != null && failedAuthHeader != currentHeader) {
                    return originalRequest.newBuilder()
                        .header(HEADER_AUTH, currentHeader)
                        .header(HEADER_RETRY_COUNT, "1")
                        .build()
                }

                val refreshResponse = runCatching {
                    refreshCall(
                        RefreshTokenRequest(
                            refreshToken = currentSession.refreshToken,
                            deviceId = currentSession.deviceId,
                        ),
                    )
                }.getOrNull()

                val body = refreshResponse?.body()
                if (refreshResponse == null || !refreshResponse.isSuccessful || body == null ||
                    body.accessToken.isBlank() || body.refreshToken.isBlank()
                ) {
                    RedactingLogger.w(TAG, "Token refresh rejected; clearing local session")
                    tokenStore.clearSession()
                    onSessionExpired()
                    return null
                }

                val expiresAt = clock() + (body.expiresInSeconds * 1000L)
                tokenStore.updateTokens(
                    accessToken = body.accessToken,
                    refreshToken = body.refreshToken,
                    expiresAtEpochMs = expiresAt,
                )

                return originalRequest.newBuilder()
                    .header(HEADER_AUTH, "Bearer ${body.accessToken}")
                    .header(HEADER_RETRY_COUNT, "1")
                    .build()
            }
        }
    }
}
