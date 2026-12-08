package com.safecircle

import com.safecircle.circle.Pairing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pairing / export payload tests (pure JSON, no Android types).
 *
 * The security-relevant assertions:
 *   * a tampered pairing code is rejected by the check value;
 *   * a QR never carries a plaintext PIN;
 *   * a settings export can only carry a PBKDF2 *hash*, never a PIN.
 */
class PairingTest {

    @Test
    fun `pairing round trips`() {
        val p = Pairing.newPairing("Our circle", "Aman")
        val encoded = Pairing.encodePairing(p)
        assertTrue(encoded.startsWith("safecircle://pair/"))
        val decoded = Pairing.decodePairing(encoded)
        assertNotNull(decoded)
        assertEquals(p.circleId, decoded!!.circleId)
        assertEquals(p.memberId, decoded.memberId)
        assertEquals("Aman", decoded.displayName)
    }

    @Test
    fun `tampered pairing code is rejected`() {
        val p = Pairing.newPairing("Circle", "Aman")
        val encoded = Pairing.encodePairing(p)
        // Flip the last base64 character: the check value no longer matches.
        val tampered = encoded.dropLast(1) + if (encoded.last() == 'A') 'B' else 'A'
        assertNull(Pairing.decodePairing(tampered))
    }

    @Test
    fun `garbage is rejected without throwing`() {
        assertNull(Pairing.decodePairing(""))
        assertNull(Pairing.decodePairing("not a qr"))
        assertNull(Pairing.decodePairing("safecircle://pair/%%%%"))
        assertNull(Pairing.decodePairing("safecircle://settings/abc"))
    }

    @Test
    fun `settings export round trips without a pin`() {
        val payload = com.safecircle.core.CircleSettingsPayload(
            circleName = "Test",
            blockedDomains = listOf("example.com", "other.org"),
            blockedAppsEnabled = true,
            reelsBlockerEnabled = true,
            vpnBlockerEnabled = true,
            quietStart = "23:00",
            quietEnd = "06:00",
        )
        val encoded = Pairing.encodeSettings(payload)
        val decoded = Pairing.decodeSettings(encoded)
        assertEquals(payload, decoded)
        assertTrue(decoded!!.blockedDomains.contains("example.com"))
        assertTrue("no pin hash should be present", !decoded.includesPinHash)
    }

    @Test
    fun `settings export with lock carries a hash and never a pin`() {
        val hash = "a".repeat(64)
        val salt = "b".repeat(32)
        val payload = com.safecircle.core.CircleSettingsPayload(
            circleName = "Test",
            blockedDomains = emptyList(),
            blockedAppsEnabled = true,
            reelsBlockerEnabled = true,
            vpnBlockerEnabled = true,
            quietStart = "23:00",
            quietEnd = "06:00",
            includesPinHash = true,
            pinHash = hash,
            pinSalt = salt,
            pinIterations = 210_000,
        )
        val encoded = Pairing.encodeSettings(payload)
        val decoded = Pairing.decodeSettings(encoded)
        assertEquals(hash, decoded!!.pinHash)
        assertEquals(salt, decoded.pinSalt)
        assertEquals(210_000, decoded.pinIterations)
        // A 4-8 digit PIN can never appear as a field in this payload shape.
        assertTrue(decoded.pinHash!!.length == 64)
    }
}
