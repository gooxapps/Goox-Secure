package com.example.security

import android.util.Log

/**
 * Redacting diagnostic logger. Scrubs bearer tokens, passwords, pairing codes, coordinates,
 * and email addresses before emitting any log output.
 */
object RedactingLogger {

    private val bearerRegex = Regex("(?i)(bearer\\s+)[a-z0-9._~+/-]+=*")
    private val keyValueSecretRegex = Regex(
        "(?i)(token|password|secret|pairing_?code|authorization|refresh_?token|access_?token)\\s*[:=]\\s*[\"']?[^\\s,\"'&}]+[\"']?",
    )
    private val coordinateRegex = Regex("(?i)(lat|latitude|lng|lon|longitude)\\s*[:=]\\s*-?\\d+(?:\\.\\d+)?")
    private val emailRegex = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")

    fun redact(message: String): String {
        var cleaned = bearerRegex.replace(message, "$1[REDACTED]")
        cleaned = keyValueSecretRegex.replace(cleaned) { match ->
            "${match.groupValues[1]}=[REDACTED]"
        }
        cleaned = coordinateRegex.replace(cleaned) { match ->
            "${match.groupValues[1]}=[REDACTED_COORD]"
        }
        cleaned = emailRegex.replace(cleaned, "[REDACTED_EMAIL]")
        return cleaned
    }

    fun i(tag: String, message: String) {
        runCatching { Log.i(tag, redact(message)) }
    }

    fun w(tag: String, message: String) {
        runCatching { Log.w(tag, redact(message)) }
    }

    fun e(tag: String, message: String, errorType: String? = null) {
        val suffix = errorType?.let { " ($it)" } ?: ""
        runCatching { Log.e(tag, redact("$message$suffix")) }
    }
}
