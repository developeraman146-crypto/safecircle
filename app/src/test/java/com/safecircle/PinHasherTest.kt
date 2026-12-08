package com.safecircle

import com.safecircle.security.PinHasher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PIN hashing tests.
 *
 * These are the tests that back the central promise: *the buddy's PIN is never stored*.
 * If any of these fail, the privacy claim in docs/PRIVACY.md is false.
 */
class PinHasherTest {

    @Test
    fun `hash is deterministic for the same salt`() {
        val salt = ByteArray(16) { it.toByte() }
        val a = PinHasher.hash("1234", salt)
        val b = PinHasher.hash("1234", salt)
        assertArrayEqualsHex(a, b)
    }

    @Test
    fun `different salts give different hashes`() {
        val a = PinHasher.create("1234")
        val b = PinHasher.create("1234")
        assertNotEquals(a.saltHex, b.saltHex)
        assertNotEquals(a.hashHex, b.hashHex)
    }

    @Test
    fun `verify accepts the right pin and rejects the wrong one`() {
        val record = PinHasher.create("482913")
        assertTrue(PinHasher.verify("482913", record))
        assertFalse(PinHasher.verify("482914", record))
        assertFalse(PinHasher.verify("1234", record))
        assertFalse(PinHasher.verify("", record))
    }

    @Test
    fun `record never contains the pin`() {
        val pin = "739201"
        val record = PinHasher.create(pin)
        // The serialized form must not include the PIN, in any obvious encoding.
        val serialized = "${record.algo}:${record.iterations}:${record.saltHex}:${record.hashHex}"
        assertFalse(serialized.contains(pin))
        assertFalse(record.saltHex.contains(pin))
        assertFalse(record.hashHex.contains(pin))
    }

    @Test
    fun `bengali digits normalise to ascii`() {
        assertEquals("482913", PinHasher.normaliseDigits("৪৮২৯১৩"))
        assertEquals("1234", PinHasher.normaliseDigits("১২৩৪"))
        // And a PIN typed on a Bengali keypad verifies against the same ASCII PIN.
        val record = PinHasher.create("482913")
        assertTrue(PinHasher.verify("৪৮২৯১৩", record))
    }

    @Test
    fun `acceptable pin length is 4 to 8 digits`() {
        assertTrue(PinHasher.isAcceptable("1234"))
        assertTrue(PinHasher.isAcceptable("12345678"))
        assertFalse(PinHasher.isAcceptable("123"))
        assertFalse(PinHasher.isAcceptable("123456789"))
        assertFalse(PinHasher.isAcceptable("12a4"))
        assertFalse(PinHasher.isAcceptable(""))
    }

    @Test
    fun `malformed records are rejected rather than throwing`() {
        assertFalse(PinHasher.verify("1234", PinHasher.Record("pbkdf2-sha256", 210_000, "zz", "zz")))
        assertFalse(PinHasher.verify("1234", PinHasher.Record("md5", 210_000, "00", "00")))
        // A weakened iteration count is refused so a tampered DB cannot lower the bar.
        val weak = PinHasher.create("1234").copy(iterations = 100)
        assertFalse(PinHasher.verify("1234", weak))
    }

    @Test
    fun `iteration count is the documented hardening level`() {
        // Changing this number weakens every existing PIN. Fail loudly if it is lowered.
        assertTrue("PBKDF2 iterations must stay >= 210k", PinHasher.ITERATIONS >= 210_000)
    }

    private fun assertArrayEqualsHex(a: ByteArray, b: ByteArray) {
        assertEquals(a.joinToString("") { "%02x".format(it) }, b.joinToString("") { "%02x".format(it) })
    }
}
