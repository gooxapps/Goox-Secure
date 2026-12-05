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
        require(isValidServerUrl(apiBaseUrl, allowHttp = !requireHttps)) {
            "API base URL must be a valid HTTP/HTTPS endpoint."
        }
    }

    companion object {
        fun normalizeBaseUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return ""
            return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
        }

        fun isValidServerUrl(rawUrl: String, allowHttp: Boolean = true): Boolean {
            val trimmed = rawUrl.trim()
            val hasValidScheme = trimmed.startsWith("https://", ignoreCase = true) ||
                (allowHttp && trimmed.startsWith("http://", ignoreCase = true))
            if (!hasValidScheme || trimmed.contains(" ")) return false
            val afterScheme = trimmed.substringAfter("://", "")
            return afterScheme.isNotBlank() && afterScheme != "/"
        }

        fun isSafeExternalUrl(url: String): Boolean {
            return url.startsWith("https://", ignoreCase = true) && !url.contains(" ")
        }
    }
}
