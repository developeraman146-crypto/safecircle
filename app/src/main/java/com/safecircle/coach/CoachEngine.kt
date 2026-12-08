package com.safecircle.coach

import com.safecircle.core.AppLanguage
import com.safecircle.core.CoachInsights
import com.safecircle.core.Plan
import com.safecircle.core.UrgeEntry
import com.safecircle.data.UrgeStore
import com.safecircle.data.PlanStore

/**
 * CoachEngine — the coach's public face.
 *
 * Pipeline for every answer:
 *
 *   1. [CoachModel] turns the user's own urge log into [CoachInsights]. Pure function.
 *   2. If an [LlmEngine] is ready (see docs/AI_COACH.md), ask it — with a prompt that
 *      contains only the user's plan, insights and chosen language. If it errors or is
 *      slow, fall through; the user never sees a spinner at 2am.
 *   3. Otherwise use [CoachScript], which is deterministic, bilingual and always available.
 *
 * The engine never writes to disk or network. It can be swapped in tests for a fake.
 */
class CoachEngine(
    private val urges: UrgeStore,
    private val planStore: PlanStore,
    private val engine: LlmEngine = HeuristicCoach(),
) {
    /** Recomputes insights from the live urge log (cheap: a few hundred rows at most). */
    fun insights(): CoachInsights = CoachModel.analyse(urges.recent(500))

    fun plan(): Plan = planStore.get()

    /** The pre-urge nudge body. Tries the model first, then the script. */
    suspend fun preUrgeNudge(language: AppLanguage): CoachNudge {
        val insights = insights()
        val plan = plan()
        val windowText = insights.urgentWindows.firstOrNull()?.let { CoachModel.describeWindow(it) }
        val modelText = if (engine.isReady) {
            engine.complete(PromptBuilder.preUrge(plan, insights, language))
        } else null
        return CoachNudge(
            title = com.safecircle.core.Bi("A gentle heads-up", "একটা ছোট্ট রিমাইন্ডার"),
            body = modelText?.takeIf { it.isNotBlank() } ?: CoachScript.preUrgeNudge(plan, insights, windowText),
            source = if (modelText.isNullOrBlank()) "script" else "model",
        )
    }

    /** Step-by-step guidance for the moment itself. */
    fun duringUrgeSteps(): List<CoachStep> {
        val insights = insights()
        return CoachScript.duringUrgeSteps(plan(), insights)
    }

    fun afterCare(delayed: Boolean, streak: Int): String =
        CoachScript.afterCare(plan(), delayed, streak)

    /** The single most useful sentence the coach can say about this user's patterns, if any. */
    fun topPatternLine(): String? {
        val insights = insights()
        if (insights.totalUrges < CoachModel.MIN_SAMPLES_FOR_PATTERN) return null
        val top = insights.triggerRisk.entries.firstOrNull() ?: return null
        return CoachScript.triggerInsight(top.key, top.value)?.dual()
    }

    /** Records what happened so tomorrow's nudges are smarter. On-device only. */
    fun record(entry: UrgeEntry) {
        urges.insert(entry)
    }

    fun close() = engine.close()

    data class CoachNudge(val title: com.safecircle.core.Bi, val body: String, val source: String)
}
