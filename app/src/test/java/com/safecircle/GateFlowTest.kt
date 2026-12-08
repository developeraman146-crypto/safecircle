package com.safecircle

import com.safecircle.core.GateResult
import com.safecircle.security.PinGate
import com.safecircle.security.PinHasher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End-to-end gate behaviour, including the cases where a well-meaning change would quietly
 * break the core rule. Each test name states the promise it guards.
 *
 * The rule: the user can never unlock, disable, or uninstall their own protection. Only the
 * buddy's PIN can. These tests are the executable form of that sentence.
 */
class GateFlowTest {

    private class Store : com.safecircle.security.BuddyPinStoreContract {
        private var record: com.safecircle.security.PinHasher.Record? = null
        private var lockedUntilValue: Long = 0L
        private var failures: Int = 0
        override fun hasPin(): Boolean = record != null
        override fun verifyPin(pin: String): Boolean =
            record?.let { PinHasher.verify(pin, it) } ?: false
        override fun failureCount(): Int = failures
        override fun incrementFailures(): Int { failures += 1; return failures }
        override fun lockedUntil(): Long = lockedUntilValue
        override fun setLockedUntil(at: Long) { lockedUntilValue = at }
        override fun clearRateLimit() { failures = 0; lockedUntilValue = 0 }
        fun arm(record: com.safecircle.security.PinHasher.Record) { this.record = record }
        fun failuresNow(): Int = failures
    }

    private class Clock(var now: Long = 1_700_000_000_000L) : com.safecircle.core.Clock {
        override fun nowMillis(): Long = now
        fun advance(ms: Long) { now += ms }
    }

    private fun armed(clock: Clock): Pair<PinGate, Store> {
        val store = Store()
        store.arm(PinHasher.create("5309"))
        store.clearRateLimit()
        return PinGate(store, clock) to store
    }

    @Test
    fun `no pin set means nothing can be unlocked`() {
        val clock = Clock()
        val gate = PinGate(Store(), clock)
        val r = gate.unlock("")
        assertTrue(r is GateResult.Denied)
        assertEquals(GateResult.Reason.NO_PIN_SET, (r as GateResult.Denied).reason)
        assertFalse(gate.isUnlocked())
    }

    @Test
    fun `correct pin unlocks for three minutes and not one second longer`() {
        val clock = Clock()
        val (gate, _) = armed(clock)
        assertTrue(gate.unlock("5309", "dns.change") is GateResult.Unlocked)

        clock.advance(PinGate.UNLOCK_TTL_SECONDS * 1000L - 1)
        assertTrue("still inside the window", gate.isUnlocked())

        clock.advance(2)
        assertFalse("expired exactly after the TTL", gate.isUnlocked())
    }

    @Test
    fun `unlock is single-use`() {
        val clock = Clock()
        val (gate, _) = armed(clock)

        assertEquals("no PIN means no action", null, gate.withBuddyUnlock("dns.change") { 1 })

        assertTrue(gate.unlock("5309", "dns.change") is GateResult.Unlocked)
        assertEquals(1, gate.withBuddyUnlock("dns.change") { 1 })
        assertFalse("the action consumed the unlock", gate.isUnlocked())
        assertNull("a second action cannot reuse it", gate.withBuddyUnlock("dns.change") { 2 })
    }

    @Test
    fun `an unlock granted for one action cannot perform another`() {
        val clock = Clock()
        val (gate, _) = armed(clock)

        assertTrue(gate.unlock("5309", "guardian.stop") is GateResult.Unlocked)
        assertNull(
            "one PIN entry must not become a skeleton key",
            gate.withBuddyUnlock("dns.disable") { 1 },
        )
        // ...and the wrong attempt must not have consumed the legitimate one.
        assertEquals(2, gate.withBuddyUnlock("guardian.stop") { 2 })
    }

    @Test
    fun `an undeclared action name is refused even while unlocked`() {
        val clock = Clock()
        val (gate, _) = armed(clock)
        gate.unlock("5309", "dns.change")
        var ran = false
        val threw = runCatching {
            gate.withBuddyUnlock("some.new.thing") { ran = true; 1 }
        }.isFailure
        assertTrue("unknown actions must be a programmer error, not a silent no-op", threw)
        assertFalse(ran)
    }

    @Test
    fun `three wrong tries start a thirty second cooldown`() {
        val clock = Clock()
        val (gate, _) = armed(clock)
        repeat(3) { gate.unlock("0000") }

        val denied = gate.unlock("5309", "dns.change")
        assertTrue(denied is GateResult.Denied)
        assertEquals(GateResult.Reason.COOLDOWN, (denied as GateResult.Denied).reason)

        clock.advance(29_000)
        assertTrue("still cooling down", gate.unlock("5309", "dns.change") is GateResult.Denied)

        clock.advance(2_000)
        assertTrue("cooldown served", gate.unlock("5309", "dns.change") is GateResult.Unlocked)
    }

    @Test
    fun `cooldown doubles up to one hour`() {
        val clock = Clock()
        val (gate, _) = armed(clock)
        repeat(12) { gate.unlock("0000") }   // four bursts of three
        gate.restoreRateLimit()
        assertTrue(gate.unlock("5309", "dns.change") is GateResult.Denied)
        clock.advance(60 * 60 * 1000L + 1)
        assertTrue("never longer than an hour", gate.unlock("5309", "dns.change") is GateResult.Unlocked)
    }

    @Test
    fun `a successful unlock clears the failure count`() {
        val clock = Clock()
        val (gate, store) = armed(clock)
        repeat(2) { gate.unlock("0000") }
        assertEquals(2, store.failuresNow())

        assertTrue(gate.unlock("5309", "dns.change") is GateResult.Unlocked)
        assertEquals("buddy got it right; the slate is clean", 0, store.failuresNow())
    }

    @Test
    fun `relock forbids further actions`() {
        val clock = Clock()
        val (gate, _) = armed(clock)
        gate.unlock("5309", "guardian.stop")
        gate.relock()
        assertFalse(gate.isUnlocked())
        assertNull(gate.withBuddyUnlock("guardian.stop") { 1 })
    }

    @Test
    fun `every protected feature is declared`() {
        val expected = setOf(
            "dns.change", "dns.disable", "guardian.stop", "guardian.start",
            "deviceadmin.deactivate", "uninstall",
            "pin.change", "pin.reset", "rule.disable.vpn", "rule.disable.reels",
            "rule.disable.blocker", "buddies.remove", "timeout.extend",
        )
        assertEquals(expected, PinGate.PROTECTED_ACTIONS)
    }
}
