package com.safecircle.core

import com.safecircle.data.CircleRepository
import com.safecircle.data.PlanStore

/**
 * UrgeMoment — one place where the "I have an urge" moment is written down.
 *
 * Keeping this logic out of the Activity means the 2am path is unit-testable and
 * identical from the widget, the notification, the Shorts overlay and the main screen.
 *
 * What is recorded, and what is not:
 *   recorded  — feeling (one of six), what you did, the outcome, an optional note YOU typed
 *   not recorded — which app you were in, which site you were on, any history
 *
 * The streak only moves on a completed delay. A slip resets the *current* count but never
 * the personal best, and the wording around it is never shaming (see CoachScript.afterCare).
 */
class UrgeMoment(private val repo: CircleRepository) {

    /** Records the tap that opens the urge screen. Cheap, local, no feeling attached yet. */
    fun noteOpened(now: Long) {
        repo.settings.put(SettingsKeys.LAST_URGE_OPENED, now.toString())
    }

    /**
     * Called when the user finishes the flow.
     * Returns the updated streak and the coach's after-care text.
     */
    fun complete(
        feeling: Feeling,
        action: String?,
        outcome: Outcome,
        note: String?,
        now: Long,
        zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    ): Result {
        repo.urges.insert(
            UrgeEntry(createdAt = now, feeling = feeling, action = action, outcome = outcome, note = note),
        )
        val self = repo.circles.selfMemberId()
        val day = Dates.dateOf(now, zone)
        val streak = when (outcome) {
            Outcome.DELAYED, Outcome.PASSED -> if (self != null) repo.streaks.increment(self, day, now) else 0
            Outcome.SLIPPED -> {
                if (self != null) repo.streaks.resetCurrent(self, now)
                0
            }
        }
        // Re-arm tomorrow's nudge from the freshly updated pattern.
        CoachSchedulerBridge.reschedule(repo)
        return Result(streak = streak, delayed = outcome != Outcome.SLIPPED)
    }

    /**
     * The "I did it" tap. This is the most common completion path, so it is one method:
     * pick the plan's action, log a delay, bump the streak, return the numbers for the UI.
     */
    fun didIt(feeling: Feeling, now: Long): Result {
        val action = repo.plan.get().whenThen
        return complete(feeling, action, Outcome.DELAYED, null, now)
    }

    fun currentStreak(): Int {
        val self = repo.circles.selfMemberId() ?: return 0
        return repo.streaks.current(self)
    }

    data class Result(val streak: Int, val delayed: Boolean)
}

/**
 * Small indirection so [UrgeMoment] (pure domain) does not import Android's alarm APIs.
 * The app wires the real scheduler in at startup; tests can leave it unwired.
 */
object CoachSchedulerBridge {
    /** Set by SafeCircleApp. Null in JVM tests. */
    var rescheduler: ((CircleRepository) -> Unit)? = null
    fun reschedule(repo: CircleRepository) {
        runCatching { rescheduler?.invoke(repo) }
    }
}
