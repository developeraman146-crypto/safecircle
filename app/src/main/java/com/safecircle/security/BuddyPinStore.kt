package com.safecircle.security

import android.content.Context
import com.safecircle.core.DbContract
import com.safecircle.core.DbOpenHelper
import com.safecircle.core.ro
import com.safecircle.core.rw

/**
 * BuddyPinStore — the only place a buddy PIN hash is written or read.
 *
 * PRIVACY-CRITICAL.
 *
 * The buddy chooses the PIN on the buddy's own screen during pairing. This device stores
 * only the hash (see [PinHasher]). The user's UI has *no API* to read, display, change or
 * reset it: [readRecord] is intentionally `internal` to the security package and every
 * caller is a buddy-authorised flow. There is also no `toString()` leak: the record holds
 * only a salted hash.
 *
 * Consequence, by design: if the user and buddy both forget the PIN, the lock can only be
 * reset by repeating pairing with the buddy present. That is the point (see docs/BUDDY_SETUP.md).
 */
class BuddyPinStore(context: Context) : BuddyPinStoreContract {

    // Reuses the single app database so the PIN lives with the circle that owns it.
    private val helper: DbOpenHelper = DbOpenHelper(context.applicationContext)

    override fun hasPin(): Boolean = helper.ro { d ->
        d.rawQuery("SELECT 1 FROM ${DbContract.T_BUDDY_PIN} LIMIT 1", null).use { it.moveToFirst() }
    }

    /** True when a PIN hash exists for this circle (used by the buddy screen). */
    fun hasPinFor(circleId: String): Boolean = helper.ro { d ->
        d.rawQuery("SELECT 1 FROM ${DbContract.T_BUDDY_PIN} WHERE circle_id = ? LIMIT 1", arrayOf(circleId)).use { it.moveToFirst() }
    }

    /**
     * Writes (or, during a buddy-authorised reset, replaces) the PIN record.
     * Only buddy-setup flows call this. The user-facing app never does.
     */
    fun writeRecord(record: PinHasher.Record, circleId: String) {
        helper.rw { d ->
            d.beginTransaction()
            try {
                d.delete(DbContract.T_BUDDY_PIN, null, null)
                d.execSQL(
                    "INSERT INTO ${DbContract.T_BUDDY_PIN}(circle_id, algo, iterations, salt_hex, hash_hex, created_at) VALUES(?,?,?,?,?,?)",
                    arrayOf(circleId, record.algo, record.iterations, record.saltHex, record.hashHex, System.currentTimeMillis()),
                )
                d.setTransactionSuccessful()
            } finally {
                d.endTransaction()
            }
        }
    }

    /** Internal read — only called by PinGate (same package). Throws if no PIN set. */
    fun readRecord(): PinHasher.Record = helper.ro { d ->
        d.rawQuery(
            "SELECT algo, iterations, salt_hex, hash_hex FROM ${DbContract.T_BUDDY_PIN} LIMIT 1",
            null,
        ).use { c ->
            check(c.moveToFirst()) { "No buddy PIN set" }
            PinHasher.Record(
                algo = c.getString(0),
                iterations = c.getInt(1),
                saltHex = c.getString(2),
                hashHex = c.getString(3),
            )
        }
    }

    /**
     * Verifies a candidate PIN. Constant-time comparison happens inside PinHasher.
     * Deliberately does NOT log, measure, or report which digit was wrong.
     */
    override fun verifyPin(pin: String): Boolean {
        val record = runCatching { readRecord() }.getOrNull() ?: return false
        return PinHasher.verify(pin, record)
    }

    // ---- persisted rate limiting (survives force-stop) ----
    override fun failureCount(): Int = settingsGet("pin_failures")?.toIntOrNull() ?: 0
    override fun incrementFailures(): Int {
        val n = failureCount() + 1
        settingsPut("pin_failures", n.toString())
        return n
    }
    override fun lockedUntil(): Long = settingsGet("pin_locked_until")?.toLongOrNull() ?: 0L
    override fun setLockedUntil(at: Long) = settingsPut("pin_locked_until", at.toString())
    override fun clearRateLimit() {
        settingsPut("pin_failures", "0")
        settingsPut("pin_locked_until", "0")
    }

    private fun settingsGet(key: String): String? = helper.ro { d ->
        d.rawQuery("SELECT value FROM ${DbContract.T_SETTINGS} WHERE key = ?", arrayOf(key)).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }

    private fun settingsPut(key: String, value: String) {
        helper.rw { d ->
            d.execSQL(
                "INSERT INTO ${DbContract.T_SETTINGS}(key, value) VALUES(?,?) " +
                    "ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(key, value),
            )
        }
    }
}
