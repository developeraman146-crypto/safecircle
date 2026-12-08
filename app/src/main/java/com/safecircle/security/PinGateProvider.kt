package com.safecircle.security

import android.content.Context
import com.safecircle.core.SystemClock

/**
 * Process-wide access to the single [PinGate].
 *
 * WHY THIS EXISTS: an unlock is a *process* fact, not a screen fact. When the lock screen
 * (LockActivity) verifies the PIN, the screen that asked for it (e.g. ProtectFragment) must
 * see the very same unlock, or the flow would dead-end: the lock screen would succeed and the
 * caller would still be refused.
 *
 * Keeping exactly one gate also keeps the in-memory failure counter, the persisted rate
 * limiter and the TTL consistent everywhere. There is no way for one screen to hold a longer
 * unlock than another.
 *
 * The instance is created lazily and restored from the database on first use, so an app that
 * was force-stopped still comes back locked out mid-cooldown.
 */
object PinGateProvider {

    @Volatile
    private var instance: PinGate? = null

    fun get(context: Context): PinGate {
        instance?.let { return it }
        return synchronized(this) {
            instance ?: PinGate(BuddyPinStore(context.applicationContext), SystemClock)
                .also { it.restoreRateLimit() }
                .also { instance = it }
        }
    }

    /** Test seam: forget the current instance (used by instrumentation tests). */
    internal fun reset() {
        synchronized(this) { instance = null }
    }
}
