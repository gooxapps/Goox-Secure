package com.example.security

import android.content.Context
import android.content.SharedPreferences
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

@JsonClass(generateAdapter = true)
data class SessionCredentials(
    val accessToken: String,
    val refreshToken: String,
    val accessTokenExpiresAtEpochMs: Long,
    val deviceId: String,
    val accountId: String,
    val accountEmail: String,
    val accountName: String,
    val deviceName: String,
    val organizationId: String? = null,
    val organizationName: String? = null,
    val linkedAtEpochMs: Long,
)

interface TokenStore {
    fun getSession(): SessionCredentials?
    fun saveSession(credentials: SessionCredentials)
    fun updateTokens(accessToken: String, refreshToken: String, expiresAtEpochMs: Long)
    fun clearSession()
}

/**
 * Stores app-scoped session tokens encrypted via Android Keystore AES-256-GCM in MODE_PRIVATE
 * preferences excluded from Android Auto Backup and Device Transfer.
 */
class SecureTokenStore(
    context: Context,
    private val cryptoProvider: CryptoProvider,
    moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build(),
) : TokenStore {

    private val prefs: SharedPreferences = context.getSharedPreferences(
        PREFS_FILE_NAME,
        Context.MODE_PRIVATE,
    )
    private val adapter = moshi.adapter(SessionCredentials::class.java)
    private val lock = Any()

    override fun getSession(): SessionCredentials? = synchronized(lock) {
        val encrypted = prefs.getString(KEY_ENCRYPTED_SESSION, null) ?: return null
        return runCatching {
            val json = cryptoProvider.decrypt(encrypted)
            adapter.fromJson(json)
        }.onFailure {
            RedactingLogger.w(TAG, "Unable to decrypt stored session; clearing corrupted state")
            prefs.edit().remove(KEY_ENCRYPTED_SESSION).apply()
        }.getOrNull()
    }

    override fun saveSession(credentials: SessionCredentials) = synchronized(lock) {
        val json = adapter.toJson(credentials)
        val encrypted = cryptoProvider.encrypt(json)
        prefs.edit().putString(KEY_ENCRYPTED_SESSION, encrypted).apply()
    }

    override fun updateTokens(
        accessToken: String,
        refreshToken: String,
        expiresAtEpochMs: Long,
    ) = synchronized(lock) {
        val current = getSession() ?: return
        saveSession(
            current.copy(
                accessToken = accessToken,
                refreshToken = refreshToken,
                accessTokenExpiresAtEpochMs = expiresAtEpochMs,
            ),
        )
    }

    override fun clearSession() = synchronized(lock) {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val TAG = "SecureTokenStore"
        private const val PREFS_FILE_NAME = "goox_secure_token_vault"
        private const val KEY_ENCRYPTED_SESSION = "enc_session_v1"
    }
}

class InMemoryTokenStore(initial: SessionCredentials? = null) : TokenStore {
    @Volatile
    private var session: SessionCredentials? = initial

    override fun getSession(): SessionCredentials? = session

    override fun saveSession(credentials: SessionCredentials) {
        session = credentials
    }

    override fun updateTokens(accessToken: String, refreshToken: String, expiresAtEpochMs: Long) {
        val current = session ?: return
        session = current.copy(
            accessToken = accessToken,
            refreshToken = refreshToken,
            accessTokenExpiresAtEpochMs = expiresAtEpochMs,
        )
    }

    override fun clearSession() {
        session = null
    }
}
