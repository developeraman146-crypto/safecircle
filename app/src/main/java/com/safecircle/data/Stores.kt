package com.safecircle.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.safecircle.core.BuddyLink
import com.safecircle.core.Circle
import com.safecircle.core.DbContract
import com.safecircle.core.DbOpenHelper
import com.safecircle.core.ro
import com.safecircle.core.rw
import com.safecircle.core.Feeling
import com.safecircle.core.Outcome
import com.safecircle.core.Plan
import com.safecircle.core.UrgeEntry
import com.safecircle.security.toHex
import com.safecircle.security.hexToBytesOrNull
import java.security.MessageDigest

/**
 * On-device storage for everything that is private to the user.
 *
 * Read this together with [DbContract]; the tables here are the complete list of what
 * SafeCircle knows about you. Every method is synchronous and cheap; callers wrap them
 * in a background dispatcher.
 */

class UrgeStore(context: Context, private val helper: DbOpenHelper = DbOpenHelper(context)) {

    fun insert(entry: UrgeEntry) {
        helper.rw { db ->
            db.execSQL(
                "INSERT INTO ${DbContract.T_FEELING}(created_at, feeling, action, outcome, note) VALUES(?,?,?,?,?)",
                arrayOf(entry.createdAt, entry.feeling.key, entry.action, entry.outcome.key, entry.note),
            )
        }
    }

    fun recent(limit: Int = 200): List<UrgeEntry> = helper.ro { db ->
        db.rawQuery(
            "SELECT id, created_at, feeling, action, outcome, note FROM ${DbContract.T_FEELING} ORDER BY created_at DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { c -> buildList { while (c.moveToNext()) add(c.toUrgeEntry()) } }
    }

    fun count(): Int = helper.ro { db ->
        db.rawQuery("SELECT COUNT(*) FROM ${DbContract.T_FEELING}", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    /** Deletes everything. Only the user can trigger this, and the UI warns first. */
    fun deleteAll() {
        helper.writableDatabase.use { it.delete(DbContract.T_FEELING, null, null) }
    }

    private fun Cursor.toUrgeEntry(): UrgeEntry = UrgeEntry(
        id = getLong(0),
        createdAt = getLong(1),
        feeling = Feeling.fromKey(getString(2)) ?: Feeling.BORED,
        action = getStringOrNull(3),
        outcome = Outcome.fromKey(getString(4)) ?: Outcome.PASSED,
        note = getStringOrNull(5),
    )

    private fun Cursor.getStringOrNull(i: Int): String? = if (isNull(i)) null else getString(i)
}

class PlanStore(context: Context, private val helper: DbOpenHelper = DbOpenHelper(context)) {

    fun get(): Plan = helper.ro { db ->
        db.rawQuery("SELECT when_then, values_text, call_buddy_enabled FROM ${DbContract.T_PLAN} WHERE id = 1", null).use { c ->
            if (c.moveToFirst()) Plan(c.getString(0), c.getString(1), c.getInt(2) != 0) else Plan()
        }
    }

    fun save(plan: Plan) {
        helper.rw { db ->
            db.execSQL(
                "UPDATE ${DbContract.T_PLAN} SET when_then = ?, values_text = ?, call_buddy_enabled = ? WHERE id = 1",
                arrayOf(plan.whenThen, plan.values, if (plan.callBuddyEnabled) 1 else 0),
            )
        }
    }
}

/** Exercise completions, one row per day. */
class ExerciseStore(context: Context, private val helper: DbOpenHelper = DbOpenHelper(context)) {

    fun isDone(day: String): Boolean = helper.ro { db ->
        db.rawQuery("SELECT 1 FROM ${DbContract.T_EXERCISE} WHERE day = ?", arrayOf(day)).use { it.moveToFirst() }
    }

    fun markDone(day: String, exerciseId: String, now: Long) {
        helper.rw { db ->
            db.execSQL(
                "INSERT OR REPLACE INTO ${DbContract.T_EXERCISE}(day, exercise_id, done_at) VALUES(?,?,?)",
                arrayOf(day, exerciseId, now),
            )
        }
    }

    fun doneDays(limit: Int = 90): List<String> = helper.ro { db ->
        db.rawQuery("SELECT day FROM ${DbContract.T_EXERCISE} ORDER BY day DESC LIMIT ?", arrayOf(limit.toString())).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
    }
}

/** Settings key/value store. Not used for anything sensitive beyond feature toggles. */
class SettingsStore(context: Context, private val helper: DbOpenHelper = DbOpenHelper(context)) {

    fun get(key: String): String? = helper.ro { db ->
        db.rawQuery("SELECT value FROM ${DbContract.T_SETTINGS} WHERE key = ?", arrayOf(key)).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }

    fun put(key: String, value: String) {
        helper.rw { db ->
            db.execSQL(
                "INSERT INTO ${DbContract.T_SETTINGS}(key, value) VALUES(?,?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(key, value),
            )
        }
    }

    fun getBoolean(key: String, def: Boolean): Boolean = get(key)?.toBooleanStrictOrNull() ?: def
    fun putBoolean(key: String, v: Boolean) = put(key, v.toString())
}

/**
 * Streak counters — the ONLY numbers that ever cross a device boundary inside a circle.
 *
 * PRIVACY-CRITICAL. Note how little this class can represent: an integer per member.
 * There is no timestamp of a feeling, no count of urges, no action list. Even if a
 * future change tried to leak more through a "streak payload", the schema physically
 * has nowhere to put it. See docs/PRIVACY.md §"What a buddy can see".
 */
class StreakStore(context: Context, private val helper: DbOpenHelper = DbOpenHelper(context)) {

    fun current(memberId: String): Int = row(memberId)?.first ?: 0
    fun best(memberId: String): Int = row(memberId)?.second ?: 0

    /** Increments a member's delay streak and returns the new value. */
    fun increment(memberId: String, day: String, now: Long): Int {
        val (current, best, lastDay) = row(memberId) ?: Triple(0, 0, null)
        val next = if (lastDay == day) current else current + 1
        val nextBest = maxOf(best, next)
        helper.rw { db ->
            db.execSQL(
                "INSERT INTO ${DbContract.T_STREAK}(member_id, current, best, last_delay_day, updated_at) VALUES(?,?,?,?,?) " +
                    "ON CONFLICT(member_id) DO UPDATE SET current = excluded.current, best = excluded.best, " +
                    "last_delay_day = excluded.last_delay_day, updated_at = excluded.updated_at",
                arrayOf(memberId, next, nextBest, day, now),
            )
        }
        return next
    }

    /** Resets the *current* streak on a slip but keeps the personal best. Never shame: no public reset. */
    fun resetCurrent(memberId: String, now: Long) {
        val best = best(memberId)
        helper.rw { db ->
            db.execSQL(
                "INSERT INTO ${DbContract.T_STREAK}(member_id, current, best, last_delay_day, updated_at) VALUES(?,?,?,?,?) " +
                    "ON CONFLICT(member_id) DO UPDATE SET current = excluded.current, updated_at = excluded.updated_at",
                arrayOf(memberId, 0, best, null, now),
            )
        }
    }

    private fun row(memberId: String): Triple<Int, Int, String?>? = helper.ro { db ->
        db.rawQuery("SELECT current, best, last_delay_day FROM ${DbContract.T_STREAK} WHERE member_id = ?", arrayOf(memberId)).use { c ->
            if (c.moveToFirst()) Triple(c.getInt(0), c.getInt(1), if (c.isNull(2)) null else c.getString(2)) else null
        }
    }
}

/**
 * Circle membership.
 *
 * A device can belong to several independent circles (V5 §C): each has its own buddies,
 * its own PIN row in buddy_pin, and its own rules. [activeCircleId] decides which one the
 * UI currently speaks for.
 */
class CircleStore(context: Context, private val helper: DbOpenHelper = DbOpenHelper(context)) {

    companion object {
        const val KEY_ACTIVE_CIRCLE = "active_circle_id"
        const val KEY_SELF_MEMBER = "self_member_id"
        const val KEY_SELF_NAME = "self_display_name"
    }

    fun activeCircleId(): String? = helper.ro { db ->
        db.rawQuery("SELECT value FROM ${DbContract.T_SETTINGS} WHERE key = ?", arrayOf(KEY_ACTIVE_CIRCLE)).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }

    fun setActiveCircle(circleId: String) {
        helper.rw { db ->
            db.execSQL(
                "INSERT INTO ${DbContract.T_SETTINGS}(key, value) VALUES(?,?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(KEY_ACTIVE_CIRCLE, circleId),
            )
        }
    }

    fun selfMemberId(): String? = setting(KEY_SELF_MEMBER)
    fun selfName(): String = setting(KEY_SELF_NAME) ?: "Me"
    fun setSelf(memberId: String, name: String) {
        putSetting(KEY_SELF_MEMBER, memberId)
        putSetting(KEY_SELF_NAME, name)
    }

    fun addMember(memberId: String, name: String, circleId: String, isSelf: Boolean, now: Long) {
        helper.rw { db ->
            db.execSQL(
                "INSERT OR REPLACE INTO ${DbContract.T_MEMBER}(member_id, display_name, circle_id, is_self, joined_at) VALUES(?,?,?,?,?)",
                arrayOf(memberId, name, circleId, if (isSelf) 1 else 0, now),
            )
        }
    }

    /**
     * Buddies in a circle, each with ONLY their shared streak. This is the lookup the
     * buddy screen uses, and it is structurally incapable of returning private data —
     * [BuddyLink] has no such field.
     *
     * A remote buddy's number comes from the explicit QR handoff ([ReceivedStreakStore]);
     * there is no network code that could fetch anything else.
     */
    fun buddies(circleId: String): List<BuddyLink> = helper.ro { db ->
        val self = selfMemberId()
        db.rawQuery(
            "SELECT m.member_id, m.display_name, IFNULL(s.current, 0) FROM ${DbContract.T_MEMBER} m " +
                "LEFT JOIN ${DbContract.T_STREAK} s ON s.member_id = m.member_id " +
                "WHERE m.circle_id = ? AND m.is_self = 0 AND m.member_id != ?",
            arrayOf(circleId, self ?: ""),
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val local = c.getInt(2)
                    // Prefer a fresh QR share from the buddy's own phone over a local default of 0.
                    val shared = receivedStreak(id)?.takeIf { com.safecircle.circle.StreakShare.isRecent(it.sharedDay) }
                    add(BuddyLink(id, c.getString(1), shared?.streak ?: local))
                }
            }
        }
    }

    /** The most recent QR-shared streak for a buddy, if one is still fresh. */
    fun receivedStreak(memberId: String): ReceivedStreakStore.SharedStreak? = helper.ro { db ->
        db.rawQuery(
            "SELECT streak, shared_day, received_at FROM ${DbContract.T_RECEIVED_STREAK} WHERE member_id = ?",
            arrayOf(memberId),
        ).use { c ->
            if (c.moveToFirst()) ReceivedStreakStore.SharedStreak(c.getInt(0), c.getString(1), c.getLong(2)) else null
        }
    }

    fun memberCount(circleId: String): Int = helper.ro { db ->
        db.rawQuery("SELECT COUNT(*) FROM ${DbContract.T_MEMBER} WHERE circle_id = ?", arrayOf(circleId)).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    private fun setting(key: String): String? = helper.ro { db ->
        db.rawQuery("SELECT value FROM ${DbContract.T_SETTINGS} WHERE key = ?", arrayOf(key)).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }

    private fun putSetting(key: String, value: String) {
        helper.rw { db ->
            db.execSQL(
                "INSERT INTO ${DbContract.T_SETTINGS}(key, value) VALUES(?,?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(key, value),
            )
        }
    }
}

/** Blocked apps and domains — the user's own rules, editable only behind the buddy gate. */
class RulesStore(context: Context, private val helper: DbOpenHelper = DbOpenHelper(context)) {

    fun addApp(packageName: String, label: String, startMin: Int, endMin: Int) {
        helper.rw { db ->
            db.execSQL(
                "INSERT OR REPLACE INTO ${DbContract.T_BLOCKED_APP}(package, label, start_min, end_min, enabled) VALUES(?,?,?,?,1)",
                arrayOf(packageName, label, startMin, endMin),
            )
        }
    }

    fun removeApp(packageName: String) {
        helper.rw { db -> db.delete(DbContract.T_BLOCKED_APP, "package = ?", arrayOf(packageName)) }
    }

    fun apps(): List<BlockedApp> = helper.ro { db ->
        db.rawQuery("SELECT package, label, start_min, end_min, enabled FROM ${DbContract.T_BLOCKED_APP}", null).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(BlockedApp(c.getString(0), c.getString(1), c.getInt(2), c.getInt(3), c.getInt(4) != 0))
                }
            }
        }
    }

    fun addDomain(domain: String, now: Long) {
        val clean = domain.trim().lowercase().removePrefix("www.")
        if (clean.isBlank()) return
        helper.rw { db ->
            db.execSQL(
                "INSERT OR IGNORE INTO ${DbContract.T_BLOCKED_DOMAIN}(domain, added_at) VALUES(?,?)",
                arrayOf(clean, now),
            )
        }
    }

    fun removeDomain(domain: String) {
        helper.rw { db -> db.delete(DbContract.T_BLOCKED_DOMAIN, "domain = ?", arrayOf(domain)) }
    }

    fun domains(): List<String> = helper.ro { db ->
        db.rawQuery("SELECT domain FROM ${DbContract.T_BLOCKED_DOMAIN} ORDER BY domain", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
    }

}

data class BlockedApp(val packageName: String, val label: String, val startMinute: Int, val endMinute: Int, val enabled: Boolean) {
    /** A window may wrap midnight (e.g. 23:00–06:00). */
    fun activeAt(minuteOfDay: Int): Boolean {
        if (!enabled) return false
        return if (startMinute <= endMinute) minuteOfDay in startMinute..endMinute
        else minuteOfDay >= startMinute || minuteOfDay <= endMinute
    }
}

/** Encouragement notes between buddies. Short, kind, and only among circle members. */
class EncouragementStore(context: Context, private val helper: DbOpenHelper = DbOpenHelper(context)) {

    fun send(from: String, to: String, text: String, now: Long) {
        helper.rw { db ->
            db.execSQL(
                "INSERT INTO ${DbContract.T_ENCOURAGE}(from_member, to_member, text, created_at, seen) VALUES(?,?,?,?,0)",
                arrayOf(from, to, text.trim().take(200), now),
            )
        }
    }

    fun inbox(memberId: String): List<Encouragement> = helper.ro { db ->
        db.rawQuery(
            "SELECT id, from_member, text, created_at, seen FROM ${DbContract.T_ENCOURAGE} WHERE to_member = ? ORDER BY created_at DESC LIMIT 50",
            arrayOf(memberId),
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(Encouragement(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3), c.getInt(4) != 0))
            }
        }
    }

    fun markAllSeen(memberId: String) {
        helper.rw { db ->
            db.execSQL("UPDATE ${DbContract.T_ENCOURAGE} SET seen = 1 WHERE to_member = ?", arrayOf(memberId))
        }
    }
}

data class Encouragement(val id: Long, val fromMember: String, val text: String, val at: Long, val seen: Boolean)

/** Small helper so QR payloads can be integrity-checked without a network trust anchor. */
/**
 * Buddies' streaks as shared by QR handoff from their own phones.
 *
 * PRIVACY-CRITICAL, by shape: the only values this store can write are a member id, a circle
 * id, an integer, and a day. There is no method here that accepts free text, so no future
 * caller can accidentally send a note or a site through the share path.
 */
class ReceivedStreakStore(context: Context, private val helper: DbOpenHelper = DbOpenHelper(context)) {

    fun put(memberId: String, circleId: String, streak: Int, sharedDay: String, now: Long) {
        if (streak < 0) return
        helper.rw { db ->
            db.execSQL(
                "INSERT INTO ${DbContract.T_RECEIVED_STREAK}(member_id, circle_id, streak, shared_day, received_at) " +
                    "VALUES(?,?,?,?,?) ON CONFLICT(member_id) DO UPDATE SET circle_id = excluded.circle_id, " +
                    "streak = excluded.streak, shared_day = excluded.shared_day, received_at = excluded.received_at",
                arrayOf(memberId, circleId, streak, sharedDay, now),
            )
        }
    }

    fun get(memberId: String): SharedStreak? = helper.ro { db ->
        db.rawQuery(
            "SELECT streak, shared_day, received_at FROM ${DbContract.T_RECEIVED_STREAK} WHERE member_id = ?",
            arrayOf(memberId),
        ).use { c ->
            if (c.moveToFirst()) SharedStreak(c.getInt(0), c.getString(1), c.getLong(2)) else null
        }
    }

    fun clear(memberId: String) {
        helper.rw { db -> db.delete(DbContract.T_RECEIVED_STREAK, "member_id = ?", arrayOf(memberId)) }
    }

    data class SharedStreak(val streak: Int, val sharedDay: String, val receivedAt: Long)
}

object PayloadCheck {
    /** Short non-cryptographic check string carried in pairing QRs to catch typos/partial scans. */
    fun of(vararg parts: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        parts.forEach { digest.update(it.toByteArray()) }
        return digest.digest().take(4).toByteArray().toHex()
    }

    fun matches(check: String, vararg parts: String): Boolean = of(*parts) == check

    fun bytes(hex: String): ByteArray? = hex.hexToBytesOrNull()
}

/** Convenience: insert an urge and update the streak in one transaction-like helper. */
class CircleRepository(
    context: Context,
    val urges: UrgeStore = UrgeStore(context),
    val plan: PlanStore = PlanStore(context),
    val exercises: ExerciseStore = ExerciseStore(context),
    val settings: SettingsStore = SettingsStore(context),
    val streaks: StreakStore = StreakStore(context),
    val receivedStreaks: ReceivedStreakStore = ReceivedStreakStore(context),
    val circles: CircleStore = CircleStore(context),
    val rules: RulesStore = RulesStore(context),
    val encouragement: EncouragementStore = EncouragementStore(context),
) {
    /** Current circle as the UI understands it (name is stored in settings to keep it simple). */
    fun activeCircle(): Circle? {
        val id = circles.activeCircleId() ?: return null
        return Circle(id = id, name = settings.get("circle_name") ?: "My circle", isActive = true)
    }
}
