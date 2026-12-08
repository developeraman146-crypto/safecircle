package com.safecircle.coach

import com.safecircle.core.CoachInsights
import com.safecircle.core.Feeling
import com.safecircle.core.Outcome
import com.safecircle.core.UrgeEntry
import java.time.ZoneId

/**
 * CoachModel — on-device pattern learning over the urge log.
 *
 * PRIVACY: this file has no imports from the network layer because there is no network
 * layer. Its only input is the local urge log ([UrgeEntry]) which never leaves the phone.
 *
 * What it learns (exactly the three things the brief asks for):
 *
 *   1. WHEN urges come       -> [hourHistogram] clusters into 1–2 minute-of-day windows.
 *   2. WHAT triggers them     -> per-[Feeling] slip ratio, smoothed with a prior so a single
 *                                bad night does not brand a feeling as "the cause".
 *   3. WHAT actually worked   -> per-[action] success ratio (delayed | passed over total),
 *                                with confidence weighting so "cold water: 3/3" outranks
 *                                "walk: 0/1" without over-fitting.
 *
 * Everything is deterministic and unit-tested (CoachModelTest) so a contributor can
 * verify the maths without a phone.
 */
object CoachModel {

    /** Minimum number of logged urges before the coach claims to "know" a pattern. */
    const val MIN_SAMPLES_FOR_PATTERN = 5

    /** How far before the usual window the pre-urge nudge fires. */
    const val NUDGE_LEAD_MINUTES = 45

    /**
     * Smoothing prior: pretend the user has already had this many neutral outcomes.
     * Chosen so that a *single* bad night cannot cross the 0.5 "I am confident" line
     * (1 slip / 1 sample -> (1+3)/(1+6) = 0.57 is still close, so we require the UI to
     * only speak at 0.6+; see CoachScript.triggerInsight). Tests pin both numbers.
     */
    private const val PRIOR_WEIGHT = 3.0

    /** Confidence line for the coach to *say* anything about a trigger. */
    const val TRIGGER_CONFIDENCE = 0.6

    fun analyse(entries: List<UrgeEntry>, zone: ZoneId = ZoneId.systemDefault()): CoachInsights {
        if (entries.isEmpty()) {
            return CoachInsights(0, emptyList(), emptyMap(), emptyMap(), null, null)
        }

        // ---- 1. WHEN: minutes-of-day histogram, 1-hour resolution ----
        val hist = IntArray(24)
        for (e in entries) {
            val at = java.time.Instant.ofEpochMilli(e.createdAt).atZone(zone)
            hist[at.hour]++
        }
        val windows = clusterWindows(hist)

        // ---- 2. WHAT TRIGGERS: feeling -> slip ratio (smoothed) ----
        val byFeeling = Feeling.entries.associateWith { f -> entries.filter { it.feeling == f } }
        val triggerRisk = LinkedHashMap<Feeling, Double>()
        for ((feeling, list) in byFeeling) {
            if (list.isEmpty()) continue
            val slips = list.count { it.outcome == Outcome.SLIPPED }
            triggerRisk[feeling] = (slips + PRIOR_WEIGHT) / (list.size + PRIOR_WEIGHT * 2)
        }
        val sortedTriggers = triggerRisk.entries.sortedByDescending { it.value }.associate { it.key to it.value }

        // ---- 3. WHAT WORKED: action -> success ratio, weighted by volume ----
        val byAction = entries.filter { !it.action.isNullOrBlank() }.groupBy { it.action!! }
        val success = linkedMapOf<String, Double>()
        for ((action, list) in byAction) {
            val wins = list.count { it.outcome == Outcome.DELAYED || it.outcome == Outcome.PASSED }
            success[action] = (wins + PRIOR_WEIGHT) / (list.size + PRIOR_WEIGHT * 2)
        }
        val ranked = success.entries.sortedByDescending { it.value }.associate { it.key to it.value }
        val best = ranked.entries.firstOrNull { byAction[it.key]!!.size >= 2 }?.key
            ?: ranked.keys.firstOrNull()

        // ---- Nudge time: lead the strongest window by NUDGE_LEAD_MINUTES ----
        val strongest = windows.maxByOrNull { w -> (0 until 24).count { h -> windowContains(w, h) && hist[h] > 0 } }
        val nudgeMinute = strongest?.let { w ->
            val startMinute = (w.first * 60) - NUDGE_LEAD_MINUTES
            ((startMinute % 1440) + 1440) % 1440
        }

        return CoachInsights(
            totalUrges = entries.size,
            urgentWindows = windows,
            triggerRisk = sortedTriggers,
            interventionSuccess = ranked,
            bestIntervention = best,
            nudgeMinuteOfDay = nudgeMinute,
        )
    }

    /**
     * Groups hours with meaningful activity into contiguous windows, wrapping midnight.
     * A window is any run of hours with at least [threshold] events where the total run
     * carries at least [MIN_SAMPLES_FOR_PATTERN] events.
     */
    fun clusterWindows(hist: IntArray, threshold: Int = 1): List<IntRange> {
        require(hist.size == 24)
        val active = BooleanArray(24) { hist[it] >= threshold }
        if (active.all { it }) return listOf(0..23)
        if (active.none { it }) return emptyList()

        // Cut the 24-hour ring at an inactive hour so it becomes a line, then find runs.
        // A run that crosses midnight (e.g. 23:00 and 01:00 both busy) must come out as ONE
        // window, so we re-join the first and last runs when they touch across the seam.
        // Cut at the START of the longest run of inactive hours, so a cluster that crosses
        // midnight (23, 0, 1) stays on one side of the cut and comes out as a single run.
        val cut = longestInactiveRunStart(active) ?: return listOf(0..23)
        val runs = mutableListOf<IntRange>()
        var k = 0
        while (k < 24) {
            val hour = (cut + k) % 24
            if (!active[hour]) { k++; continue }
            val runStart = hour
            var runEnd = hour
            while (k < 24 && active[(cut + k) % 24]) {
                runEnd = (cut + k) % 24
                k++
            }
            runs.add(windowOf(runStart, runEnd))
        }
        if (runs.isEmpty()) return emptyList()

        if (runs.size >= 2) {
            val first = runs.first()
            val last = runs.last()
            // Joined across the seam when the last run ends just before the first begins.
            if ((last.last + 1) % 24 == first.first) {
                runs[0] = windowOf(last.first, first.last)
                runs.removeAt(runs.size - 1)
            }
        }

        return runs.filter { w ->
            val inWindow = (0 until 24).sumOf { h -> if (windowContains(w, h)) hist[h] else 0 }
            inWindow >= MIN_SAMPLES_FOR_PATTERN || runs.size == 1
        }
    }

    /** Returns the hour that begins the longest stretch of inactive hours (ring-aware). */
    private fun longestInactiveRunStart(active: BooleanArray): Int? {
        var bestStart = -1
        var bestLen = 0
        for (start in 0 until 24) {
            if (active[start]) continue
            var len = 0
            while (len < 24 && !active[(start + len) % 24]) len++
            if (len > bestLen) { bestLen = len; bestStart = start }
        }
        return if (bestStart >= 0) bestStart else null
    }

    /**
     * A window either runs forward (22..23) or wraps midnight (23..2). Both are represented
     * as a plain inclusive [IntRange]; [contains] knows how to read a wrapping one, and
     * [sumOf] over it is only ever used for non-wrapping windows below.
     */
    private fun windowOf(start: Int, end: Int): IntRange = IntRange(start, end)

    /** True when [hour] falls inside [window], wrapping midnight correctly. */
    fun windowContains(window: IntRange, hour: Int): Boolean =
        if (window.first <= window.last) hour in window else hour >= window.first || hour <= window.last

    /** Formats a window for a notification: "22:00–01:00". */
    fun describeWindow(window: IntRange): String {
        val a = "%02d:00".format(window.first)
        val b = "%02d:00".format(window.last + 1)
        return "$a–$b"
    }
}
