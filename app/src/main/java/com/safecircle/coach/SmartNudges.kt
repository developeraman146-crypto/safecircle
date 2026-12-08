package com.safecircle.coach

import android.content.Context
import com.safecircle.R
import com.safecircle.core.Bi
import com.safecircle.core.Dates
import com.safecircle.core.GuardianNotifier
import com.safecircle.core.Plan

/**
 * SmartNudges — the two gentle, on-device nudges from the V1 brief plus the coach's own
 * pre-urge timing.
 *
 *   1. Late-night spike: several app opens between 23:00 and 06:00 → one kind reminder
 *      that the plan exists. Never "you're at it again".
 *   2. Long idle: no phone activity for [IDLE_HOURS] → a light "still here?" nudge, because
 *      a long quiet stretch can be a good day or a hard one.
 *   3. Pre-urge: handled by [CoachEngine] + [CoachNudgeWorker], scheduled a little before
 *      the user's usual window.
 *
 * All inputs are timestamps from Android's UsageStats (counts and times only — no app names,
 * no content). Nothing is stored beyond a "last nudged at" marker so the app does not nag.
 */
class SmartNudges(private val context: Context) {

    data class UsageSnapshot(
        val lateNightEvents: Int,
        val lastActivityAtMillis: Long,
        val nowMillis: Long,
    )

    companion object {
        const val LATE_NIGHT_EVENT_THRESHOLD = 8
        const val IDLE_HOURS = 6
        const val MIN_HOURS_BETWEEN_NUDGES = 20
        private const val PREFS = "safecircle_nudges"
        private const val KEY_LAST_LATE = "last_late_night_day"
        private const val KEY_LAST_IDLE = "last_idle_at"
    }

    /** Returns the nudge that was shown (or null). Kept pure-ish for tests via the prefs seam. */
    fun evaluate(usage: UsageSnapshot, plan: Plan, allowNudge: Boolean): Nudge? {
        if (!allowNudge) return null
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = usage.nowMillis
        val today = Dates.dateOf(now, java.time.ZoneId.systemDefault())

        // --- 1. Late-night spike, once per night ---
        val lastLate = prefs.getString(KEY_LAST_LATE, null)
        if (usage.lateNightEvents >= LATE_NIGHT_EVENT_THRESHOLD && lastLate != today) {
            prefs.edit().putString(KEY_LAST_LATE, today).apply()
            val n = Nudge(
                title = context.getString(R.string.nudge_late_title),
                body = Bi(
                    "It's late. If the night feels long, your plan is ready: ${plan.whenThen}. No pressure — just a light on.",
                    "রাত হয়ে গেছে। রাতটা যদি লম্বা লাগে, আপনার পরিকল্পনা তৈরি আছে: ${plan.whenThen}। কোনো চাপ নেই।",
                ).dual(),
            )
            GuardianNotifier.showCoachNudge(context, n.title, n.body)
            return n
        }

        // --- 2. Long idle ---
        val lastIdle = prefs.getLong(KEY_LAST_IDLE, 0L)
        val idleMillis = now - usage.lastActivityAtMillis
        val longEnough = usage.lastActivityAtMillis > 0 && idleMillis >= IDLE_HOURS * 60 * 60 * 1000L
        val cooldownOver = (now - lastIdle) >= MIN_HOURS_BETWEEN_NUDGES * 60 * 60 * 1000L
        if (longEnough && cooldownOver) {
            prefs.edit().putLong(KEY_LAST_IDLE, now).apply()
            val n = Nudge(
                title = context.getString(R.string.nudge_idle_title),
                body = Bi(
                    "Quiet stretch. However today is going, you're not on your own with it.",
                    "শান্ত একটা সময়। আজ যেমনই যাক, আপনি একা নন।",
                ).dual(),
            )
            GuardianNotifier.showCoachNudge(context, n.title, n.body)
            return n
        }
        return null
    }

    data class Nudge(val title: String, val body: String)
}
