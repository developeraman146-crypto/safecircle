package com.safecircle.circle

import com.safecircle.core.Ids
import com.safecircle.data.PayloadCheck
import android.util.Base64

/**
 * Streak handoff — the *only* thing that ever crosses between two phones on a normal day.
 *
 * WHY THIS EXISTS: SafeCircle has no server and no network permission, so a buddy's phone
 * cannot "fetch" a streak. The brief's rule is that buddies see **only streak counts**, with
 * consent. That rule is honoured literally: the user taps "Share my streak", a QR appears
 * containing one integer and a member id, and the buddy scans it on their own phone. If the
 * user never taps it, nothing crosses.
 *
 * WHAT IS IN THE PAYLOAD, EXACTLY:
 *   v   format version (1)
 *   t   "streak"
 *   c   circle id           (so a scan cannot leak into a different circle)
 *   m   the *sharing* member id
 *   s   streak count        (an integer; the only measurement in the whole project)
 *   d   day bucket          ("2026-12-08" — so a stale scan can be recognised and ignored)
 *   k   tamper check over (c, m, s, d)
 *
 * WHAT IS NOT IN THE PAYLOAD: feelings, notes, the plan, the "why", blocked sites, coach
 * insights, device ids, names beyond the member id already in the circle. This class has no
 * code path that can put them in, and [StreakPayload] has no field for them.
 *
 * The QR is short-lived by nature (it shows what was true at the moment it was drawn), it is
 * single-purpose, and it is pointless to screenshot for later use because the receiving app
 * ignores a share older than [MAX_AGE_DAYS].
 */
object StreakShare {

    const val SCHEME = "safecircle"

    /** A share older than this is ignored: streaks change, stale numbers mislead. */
    const val MAX_AGE_DAYS = 3L

    fun encode(p: StreakPayload): String {
        val json = Json.Writer()
            .putInt("v", p.v)
            .putString("t", "streak")
            .putString("c", p.circleId)
            .putString("m", p.memberId)
            .putInt("s", p.streak)
            .putString("d", p.day)
            .putString("k", check(p.circleId, p.memberId, p.streak, p.day))
            .build()
        return "$SCHEME://streak/" + Base64.encodeToString(json.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP)
    }

    fun decode(raw: String): StreakPayload? = runCatching {
        val prefix = "$SCHEME://streak/"
        if (!raw.startsWith(prefix)) return null
        val body = raw.substring(prefix.length)
        val json = Json.parseObject(String(Base64.decode(body, Base64.URL_SAFE or Base64.NO_WRAP))) ?: return null
        if (json.optInt("v") != 1 || json.optString("t") != "streak") return null
        val circleId = json.requiredString("c") ?: return null
        val memberId = json.requiredString("m") ?: return null
        val streak = json.requiredInt("s") ?: return null
        val day = json.requiredString("d") ?: return null
        if (json.optString("k") != check(circleId, memberId, streak, day)) return null
        if (streak < 0) return null
        if (!isRecent(day)) return null
        StreakPayload(1, circleId, memberId, streak, day)
    }.getOrNull()

    /** Builds a payload for the current state; call only after an explicit user tap. */
    fun payload(circleId: String, memberId: String, streak: Int, day: String): StreakPayload =
        StreakPayload(
            v = 1,
            circleId = circleId,
            memberId = memberId,
            streak = streak,
            day = day,
        )

    fun newMemberId(): String = Ids.newId(8)

    /** True when [day] (yyyy-MM-dd) is within [MAX_AGE_DAYS] of [today]. */
    fun isRecent(day: String, today: String = java.time.LocalDate.now().toString()): Boolean =
        runCatching {
            val shared = java.time.LocalDate.parse(day)
            val now = java.time.LocalDate.parse(today)
            val age = java.time.temporal.ChronoUnit.DAYS.between(shared, now)
            age in 0..MAX_AGE_DAYS
        }.getOrDefault(false)

    private fun check(circleId: String, memberId: String, streak: Int, day: String): String =
        PayloadCheck.of(circleId, memberId, "$streak|$day")
}

/** The whole content of a streak share. There is nowhere to put anything private. */
data class StreakPayload(
    val v: Int,
    val circleId: String,
    val memberId: String,
    val streak: Int,
    val day: String,
)
