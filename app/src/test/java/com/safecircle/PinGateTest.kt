package com.safecircle

import com.safecircle.core.FixedClock
import com.safecircle.core.GateResult
import com.safecircle.security.PinGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PinGate tests — the core rule lives here.
 *
 * The gate is the only thing that can authorise a lock change, so its behaviour is
 * specified exhaustively:
 *   * no PIN set            -> refuse
 *   * wrong PIN             -> refuse, and count it
 *   * 3 failures            -> cooldown (persisted, survives force-stop)
 *   * right PIN             -> unlock, valid for the TTL only
 *   * protected action      -> allowed only with a fresh unlock
 *   * unknown action name   -> programmer error, thrown immediately
 */
class PinGateTest {

    /** In-memory stand-in for BuddyPinStore: same contract, no Android. */
    private class FakeStore : com.safecircle.security.BuddyPinStoreContract {
        var pin: String? = null
        var failures = 0
        var lockedUntilValue = 0L
        override fun hasPin(): Boolean = pin != null
        override fun verifyPin(pin: String): Boolean = this.pin == pin
        override fun failureCount(): Int = failures
        override fun incrementFailures(): Int { failures++; return failures }
        override fun lockedUntil(): Long = lockedUntilValue
        override fun setLockedUntil(at: Long) { lockedUntilValue = at }
        override fun clearRateLimit() { failures = 0; lockedUntilValue = 0 }
    }

    private fun gate(store: FakeStore, clock: FixedClock = FixedClock(1_000_000L)): PinGate = PinGate(store, clock)

    @Test
    fun `no pin set means nothing can unlock`() {
        val g = gate(FakeStore())
        assertEquals(GateResult.Denied(GateResult.Reason.NO_PIN_SET), g.unlock("1234"))
        assertFalse(g.isUnlocked())
    }

    @Test
    fun `correct pin unlocks for the ttl only`() {
        val store = FakeStore().apply { pin = "4821" }
        val clock = FixedClock(1_000_000L)
        val g = PinGate(store, clock)
        assertEquals(GateResult.Unlocked, g.unlock("4821"))
        assertTrue(g.isUnlocked())
        clock.advance((PinGate.UNLOCK_TTL_SECONDS + 1) * 1000)
        assertFalse("unlock must expire", g.isUnlocked())
    }

    @Test
    fun `wrong pin is denied and counted`() {
        val store = FakeStore().apply { pin = "4821" }
        val g = gate(store)
        assertEquals(GateResult.Denied(GateResult.Reason.WRONG_PIN), g.unlock("1234"))
        assertEquals(1, store.failures)
        assertFalse(g.isUnlocked())
    }

    @Test
    fun `three failures trigger a cooldown that blocks even the right pin`() {
        val store = FakeStore().apply { pin = "4821" }
        val clock = FixedClock(1_000_000L)
        val g = PinGate(store, clock)
        repeat(3) { g.unlock("0000") }
        val r = g.unlock("4821")
        assertTrue(r is GateResult.Denied)
        assertEquals(GateResult.Reason.COOLDOWN, (r as GateResult.Denied).reason)
        assertFalse(g.isUnlocked())
        // After the cooldown the right PIN works again.
        clock.advance(31_000)
        assertEquals(GateResult.Unlocked, g.unlock("4821"))
    }

    @Test
    fun `cooldown survives a new gate instance (force-stop) using persisted state`() {
        val store = FakeStore().apply { pin = "4821" }
        val clock = FixedClock(1_000_000L)
        repeat(3) { gate(store, clock).unlock("0000") }
        // Fresh process, same persisted state:
        val g2 = PinGate(store, clock).also { it.restoreRateLimit() }
        val r = g2.unlock("4821")
        assertEquals(GateResult.Reason.COOLDOWN, (r as GateResult.Denied).reason)
    }

    @Test
    fun `protected actions require a fresh unlock`() {
        val g = gate(FakeStore().apply { pin = "4821" })
        assertNull("must refuse before unlock", g.withBuddyUnlock("dns.change") { "done" })
        // An unlock is granted *for an action*; a bare unlock authorises nothing.
        g.unlock("4821", "dns.change")
        assertEquals("done", g.withBuddyUnlock("dns.change") { "done" })
        g.relock()
        assertNull("must refuse after relock", g.withBuddyUnlock("dns.change") { "done" })
    }

    @Test(expected = IllegalArgumentException::class)
    fun `undeclared actions are a programming error`() {
        val g = gate(FakeStore().apply { pin = "4821" })
        g.unlock("4821", "dns.change")
        g.withBuddyUnlock("something.new.and.dangerous") { Unit }
    }

    @Test
    fun `every sensitive action name is declared`() {
        val required = listOf(
            "dns.change", "dns.disable", "guardian.stop", "deviceadmin.deactivate",
            "uninstall", "pin.change", "pin.reset", "rule.disable.vpn",
            "rule.disable.reels", "rule.disable.blocker", "buddies.remove", "timeout.extend",
        )
        assertNotNull(PinGate.PROTECTED_ACTIONS)
        required.forEach { assertTrue("missing protected action: $it", it in PinGate.PROTECTED_ACTIONS) }
    }

    @Test
    fun `malformed pin input is denied rather than throwing`() {
        val g = gate(FakeStore().apply { pin = "4821" })
        assertEquals(GateResult.Denied(GateResult.Reason.WRONG_PIN), g.unlock("abcd"))
        assertEquals(GateResult.Denied(GateResult.Reason.WRONG_PIN), g.unlock(""))
        assertEquals(GateResult.Denied(GateResult.Reason.WRONG_PIN), g.unlock("12"))
    }
}
