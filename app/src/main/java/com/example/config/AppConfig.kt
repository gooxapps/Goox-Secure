package com.example.config

import com.example.BuildConfig

data class AppConfig(
    val apiBaseUrl: String = normalizeBaseUrl(BuildConfig.API_BASE_URL),
    val privacyPolicyUrl: String = BuildConfig.PRIVACY_POLICY_URL,
    val supportUrl: String = BuildConfig.SUPPORT_URL,
    val appVersionName: String = BuildConfig.VERSION_NAME,
    val isDebugBuild: Boolean = BuildConfig.DEBUG,
    val requireHttps: Boolean = !BuildConfig.DEBUG,
) {
    init {
        require(apiBaseUrl.startsWith("https://") || (!requireHttps && apiBaseUrl.startsWith("http://"))) {
            "API base URL must use HTTPS in production builds."
        }
    }

    companion object {
        fun normalizeBaseUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
        }

        fun isSafeExternalUrl(url: String): Boolean {
            return url.startsWith("https://", ignoreCase = true) && !url.contains(" ")
        }
    }
}
