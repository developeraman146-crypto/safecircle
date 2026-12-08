package com.safecircle.security

import android.app.ActivityManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import com.safecircle.core.Dates
import com.safecircle.data.CircleRepository
import java.time.ZoneId

/**
 * App blocker with time windows (e.g. "browsers 23:00–06:00").
 *
 * HOW IT WORKS, AND WHAT IT DELIBERATELY DOES NOT DO:
 *
 *  * It polls `UsageStatsManager` for *activity-resume events* — the system's own record that
 *    an app came to the foreground. It reads package names and timestamps, never screen content.
 *    This needs no special permission (`PACKAGE_USAGE_STATS` is deliberately not requested), at
 *    the cost of learning about a launch a moment late — typically within a few seconds.
 *  * When a blocked app is opened inside its window, the guardian brings SafeCircle's own
 *    screen to the front with a calm explanation and the buddy option. It does not panic-close
 *    the other app, does not show a modal that traps the user, and does not lock the phone.
 *    The pause is the intervention; a fight would only add shame.
 *  * Blocking is only active when the user has rules whose window contains "now".
 *
 * The decision itself ([shouldBlock]) is a pure function so it is unit-tested.
 */
class AppBlockGuard(private val context: Context) {

    private val repo = CircleRepository(context)

    /** Pure decision: is [packageName] blocked at [minuteOfDay]? */
    fun shouldBlock(packageName: String, minuteOfDay: Int): Boolean {
        if (packageName == context.packageName) return false
        return repo.rules.apps().any { it.packageName == packageName && it.activeAt(minuteOfDay) }
    }

    /** Packages that were brought to the foreground since [since] (bounded, local). */
    fun recentlyResumedPackages(sinceMillis: Long): List<Pair<String, Long>> {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return emptyList()
        val now = System.currentTimeMillis()
        val events: UsageEvents = runCatching { usm.queryEvents(sinceMillis, now) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<Pair<String, Long>>()
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                out.add(event.packageName to event.timeStamp)
            }
        }
        return out
    }

    /**
     * Runs one check. Returns the blocked app's label when something must be shown, else null.
     * Called by the guardian each tick; cheap because it looks back only [LOOKBACK_MS].
     */
    fun evaluate(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): BlockedHit? {
        val rules = repo.rules.apps().filter { it.enabled }
        if (rules.isEmpty()) return null

        val minute = Dates.minuteOfDay(now, zone)
        val candidates = rules.filter { it.activeAt(minute) }
        if (candidates.isEmpty()) return null

        val since = (now - LOOKBACK_MS).coerceAtLeast(0)
        val hit = recentlyResumedPackages(since)
            .asReversed()
            .firstOrNull { (pkg, _) -> candidates.any { it.packageName == pkg } }
            ?: return null

        // Debounce: do not nag more than once per DEBOUNCE_MS for the same rule.
        val key = "app_block_last_${hit.first}"
        val last = repo.settings.get(key)?.toLongOrNull() ?: 0L
        if (now - last < DEBOUNCE_MS) return null
        repo.settings.put(key, now.toString())

        val label = candidates.firstOrNull { it.packageName == hit.first }?.label ?: hit.first
        return BlockedHit(packageName = hit.first, label = label)
    }

    /** Brings SafeCircle's own pause screen to the front for a blocked app. */
    fun showBlockedScreen(hit: BlockedHit) {
        val intent = Intent(context, com.safecircle.ui.AppBlockedActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(com.safecircle.ui.AppBlockedActivity.EXTRA_PACKAGE, hit.packageName)
            .putExtra(com.safecircle.ui.AppBlockedActivity.EXTRA_LABEL, hit.label)
        runCatching { context.startActivity(intent) }
    }

    /** True when the app is currently the foreground app (so the guardian does not interrupt itself). */
    @Suppress("DEPRECATION")
    fun isSelfInForeground(): Boolean {
        if (Build.VERSION.SDK_INT >= 23) {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
            return am.runningAppProcesses?.any {
                it.processName == context.packageName &&
                    it.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
            } ?: false
        }
        return false
    }

    data class BlockedHit(val packageName: String, val label: String)

    companion object {
        /** Look back far enough to cover a guardian tick plus scheduling jitter. */
        const val LOOKBACK_MS = 2 * 60 * 1000L

        /** Do not repeat the pause for the same app within this window. */
        const val DEBOUNCE_MS = 15 * 60 * 1000L
    }
}
