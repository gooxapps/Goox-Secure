package com.example

import com.example.security.RedactingLogger
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactingLoggerTest {

    @Test
    fun `redacts bearer tokens, passwords, pairing codes, emails, and coordinates`() {
        val raw = "Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.secret token=abc123 password=MySecret99 pairing_code=GOOX-1111 user@example.com lat=37.7749 lng=-122.4194"
        val redacted = RedactingLogger.redact(raw)

        assertFalse(redacted.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(redacted.contains("abc123"))
        assertFalse(redacted.contains("MySecret99"))
        assertFalse(redacted.contains("GOOX-1111"))
        assertFalse(redacted.contains("user@example.com"))
        assertFalse(redacted.contains("37.7749"))
        assertFalse(redacted.contains("-122.4194"))
        assertTrue(redacted.contains("[REDACTED]"))
        assertTrue(redacted.contains("[REDACTED_EMAIL]"))
        assertTrue(redacted.contains("[REDACTED_COORD]"))
    }
}
