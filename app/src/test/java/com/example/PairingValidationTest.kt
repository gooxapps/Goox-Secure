package com.example

import com.example.domain.PairingInputResult
import com.example.domain.PairingValidation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingValidationTest {

    @Test
    fun `parses valid short-lived pairing code`() {
        val result = PairingValidation.parsePairingInput("gx-123-456")
        assertTrue(result is PairingInputResult.Valid)
        val valid = result as PairingInputResult.Valid
        assertEquals("GX-123-456", valid.sessionId)
        assertEquals("GX-123-456", valid.oneTimeCode)
        assertEquals(false, valid.hasExplicitSessionId)

        val numericResult = PairingValidation.parsePairingInput("123456")
        assertTrue(numericResult is PairingInputResult.Valid)
        assertEquals("123456", (numericResult as PairingInputResult.Valid).oneTimeCode)
        assertEquals(false, numericResult.hasExplicitSessionId)
    }

    @Test
    fun `parses valid JSON QR payload from GOOX Secure dashboard`() {
        val raw = """{"pairingSessionId":"42","code":"GX-123-456","expiresAt":"2026-12-05T00:00:00Z"}"""
        val result = PairingValidation.parsePairingInput(raw)
        assertTrue(result is PairingInputResult.Valid)
        val valid = result as PairingInputResult.Valid
        assertEquals("42", valid.sessionId)
        assertEquals("GX-123-456", valid.oneTimeCode)
        assertEquals(true, valid.hasExplicitSessionId)
    }

    @Test
    fun `parses valid structured goox QR payload`() {
        val result = PairingValidation.parsePairingInput("goox://pair?session=ps_918273&code=AB12-CD34")
        assertTrue(result is PairingInputResult.Valid)
        val valid = result as PairingInputResult.Valid
        assertEquals("ps_918273", valid.sessionId)
        assertEquals("AB12-CD34", valid.oneTimeCode)
        assertEquals(true, valid.hasExplicitSessionId)
    }

    @Test
    fun `rejects arbitrary web URLs to prevent API host spoofing`() {
        val result = PairingValidation.parsePairingInput("https://attacker.example/pair?code=123456")
        assertTrue(result is PairingInputResult.Invalid)
    }

    @Test
    fun `rejects blank or malformed QR payloads`() {
        assertTrue(PairingValidation.parsePairingInput("   ") is PairingInputResult.Invalid)
        assertTrue(PairingValidation.parsePairingInput("goox://pair?session=bad&code=12") is PairingInputResult.Invalid)
        assertTrue(PairingValidation.parsePairingInput("123") is PairingInputResult.Invalid)
    }

    @Test
    fun `validates device name and sign-in credentials`() {
        assertNull(PairingValidation.validateDeviceName("Pixel 9 Pro"))
        assertNotNull(PairingValidation.validateDeviceName("A"))
        assertNotNull(PairingValidation.validateDeviceName("x".repeat(61)))

        assertNull(PairingValidation.validateSignInCredentials("user@example.com", "Str0ngPass!"))
        assertNotNull(PairingValidation.validateSignInCredentials("not-an-email", "Str0ngPass!"))
        assertNotNull(PairingValidation.validateSignInCredentials("user@example.com", "short"))
    }
}
