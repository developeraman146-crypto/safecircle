package com.safecircle.security

import com.safecircle.core.Clock
import com.safecircle.core.GateResult

/**
 * PinGate — the single chokepoint for every lock-sensitive action.
 *
 * SAFETY-CRITICAL. The core rule of SafeCircle is:
 *
 *      The user cannot unlock or disable their own protection.
 *      The unlock PIN is held by the BUDDY, and every lock change requires it.
 *
 * How that rule is made structural rather than a matter of UI discipline:
 *
 *  * This class is the only thing that can answer "may this action proceed?". Every
 *    lock-mutating call site (DNS change, disabling the guardian, uninstall, VPN
 *    exemption, timeout extension, changing the PIN) takes a [PinGate] and any action
 *    without a *fresh* successful unlock is refused.
 *  * The PIN hash is owned by [BuddyPinStore], which refuses every read from normal
 *    user-facing code paths (see that file). The user's own UI has no method that can
 *    set or read the PIN; only the buddy-setup flow writes it, and only once.
 *  * Failed attempts are rate-limited with an exponential cooldown that survives
 *    force-stop (persisted), so a user cannot grind a 4-digit PIN in a night.
 *  * There is intentionally no "forgot PIN" that the user can trigger alone.
 *    Recovery requires the buddy to be physically present for setup again — the
 *    friction is the feature. See docs/BUDDY_SETUP.md.
 *
 * Time-to-live of an unlock: an unlock is valid for [UNLOCK_TTL_SECONDS]. After that
 * the action must be re-authorised, so "unlock once, then disable everything" is not
 * possible in a single sitting.
 */
/** The slice of [BuddyPinStore] the gate needs. Lets tests run on a plain JVM. */
interface BuddyPinStoreContract {
    fun hasPin(): Boolean
    fun verifyPin(pin: String): Boolean
    fun failureCount(): Int
    fun incrementFailures(): Int
    fun lockedUntil(): Long
    fun setLockedUntil(at: Long)
    fun clearRateLimit()
}

class PinGate(
    private val store: BuddyPinStoreContract,
    private val clock: Clock,
) {
    companion object {
        fun isValidPinFormat(pin: String): Boolean = PinHasher.isAcceptable(PinHasher.normaliseDigits(pin))

        const val UNLOCK_TTL_SECONDS = 180L       // 3 minutes per authorised action
        const val MAX_ATTEMPTS_BEFORE_COOLDOWN = 3
        const val BASE_COOLDOWN_SECONDS = 30L
        const val MAX_COOLDOWN_SECONDS = 60L * 60L // 1 hour cap

        /**
         * Sensitive actions that must never run without a fresh buddy unlock.
         *
         * An unlock is *per action*: granting `guardian.stop` does NOT let `dns.disable`
         * through, and an unlock is *single use* — it is consumed by the action it was
         * granted for. This is stricter than a plain TTL, and deliberately so: one PIN entry
         * must not become a three-minute skeleton key over every lock in the app.
         */
        val PROTECTED_ACTIONS = setOf(
            "dns.change",
            "dns.disable",
            "guardian.stop",
            "guardian.start",          // turning protection back on is safe, but recorded
            "deviceadmin.deactivate",
            "uninstall",
            "pin.change",
            "pin.reset",
            "rule.disable.vpn",
            "rule.disable.reels",
            "rule.disable.blocker",
            "buddies.remove",
            "timeout.extend",
        )
    }

    /** When set, an unlock is valid *only* for this action and is consumed by it. */
    private var unlockedAction: String? = null
    private var unlockedAtMillis: Long? = null
    private var failures = 0
    private var lastFailureAtMillis: Long = 0L
    private var lockedUntilMillis: Long = 0L

    /** True when the buddy PIN has been set for the active circle. */
    fun isPinSet(): Boolean = store.hasPin()

    /**
     * True when there is currently a valid (non-expired) buddy unlock.
     *
     * Callers that are about to perform a specific action must use
     * [isUnlockedFor] instead — a bare [isUnlocked] check would accept an unlock granted
     * for a *different* action.
     */
    fun isUnlocked(): Boolean = isUnlockedFor(unlockedAction)

    /** True when the current unlock was granted for [action] and has not expired or been used. */
    fun isUnlockedFor(action: String?): Boolean {
        val at = unlockedAtMillis ?: return false
        if (unlockedAction != action) return false
        return (clock.nowMillis() - at) < UNLOCK_TTL_SECONDS * 1000
    }

    /** The action this unlock was granted for, or null when locked. For UI copy only. */
    fun unlockedActionName(): String? = if (isUnlocked()) unlockedAction else null

    /** Remaining cooldown in seconds; 0 when the user may try a PIN now. */
    fun cooldownRemainingSeconds(): Int {
        val left = lockedUntilMillis - clock.nowMillis()
        return if (left <= 0) 0 else ((left + 999) / 1000).toInt()
    }

    /**
     * Verifies a buddy PIN. On success returns [GateResult.Unlocked] and starts the TTL.
     * On failure returns [GateResult.Denied] with the reason and, when relevant, the
     * remaining cooldown. Uses the persisted rate-limiter so a force-stop does not reset it.
     */
    fun unlock(pin: String, forAction: String? = null): GateResult {
        if (forAction != null) {
            require(forAction in PROTECTED_ACTIONS) {
                "Unknown protected action '$forAction' — declare it in PROTECTED_ACTIONS first."
            }
        }
        if (!store.hasPin()) return GateResult.Denied(GateResult.Reason.NO_PIN_SET)
        if (!PinGate.isValidPinFormat(pin)) return GateResult.Denied(GateResult.Reason.WRONG_PIN)

        val cooldown = cooldownRemainingSeconds()
        if (cooldown > 0) return GateResult.Denied(GateResult.Reason.COOLDOWN, cooldown)

        val ok = store.verifyPin(pin)
        val now = clock.nowMillis()
        if (ok) {
            unlockedAction = forAction
            unlockedAtMillis = now
            failures = 0
            lastFailureAtMillis = 0
            lockedUntilMillis = 0
            store.clearRateLimit()
            return GateResult.Unlocked
        }

        failures = store.incrementFailures()
        lastFailureAtMillis = now
        if (failures >= MAX_ATTEMPTS_BEFORE_COOLDOWN) {
            val over = failures - MAX_ATTEMPTS_BEFORE_COOLDOWN
            val base = BASE_COOLDOWN_SECONDS shl over.coerceAtMost(10)
            val secs = base.coerceAtMost(MAX_COOLDOWN_SECONDS)
            lockedUntilMillis = now + secs * 1000
            store.setLockedUntil(lockedUntilMillis)
            return GateResult.Denied(GateResult.Reason.COOLDOWN, secs.toInt())
        }
        return GateResult.Denied(GateResult.Reason.WRONG_PIN)
    }

    /**
     * Runs [block] only if the gate has a fresh unlock. Every protected action must call
     * this; there is no other sanctioned way to perform one.
     */
    fun <T> withBuddyUnlock(action: String, block: () -> T): T? {
        require(action in PROTECTED_ACTIONS) { "Unknown protected action '$action' — declare it in PROTECTED_ACTIONS first." }
        if (!isUnlockedFor(action)) return null
        // Single use: consume before running, so a crash inside the action cannot leave a
        // reusable unlock behind, and an action cannot re-enter itself.
        unlockedAtMillis = null
        unlockedAction = null
        return block()
    }

    /** Explicitly forgets the unlock (called by the lock screen after an action completes, and on pause). */
    fun relock() {
        unlockedAtMillis = null
        unlockedAction = null
    }

    /** Restores the persisted rate limiter at app start. */
    fun restoreRateLimit() {
        failures = store.failureCount()
        lockedUntilMillis = store.lockedUntil()
    }
}
