package com.safecircle.coach

import com.safecircle.core.AppLanguage
import com.safecircle.core.CoachInsights
import com.safecircle.core.Plan

/**
 * LlmEngine — the on-device model seam.
 *
 * V5 §B asks for a small on-device model (Qwen2.5-0.5B class) that never leaves the phone.
 * Reality check, stated plainly because this project is honest by design:
 *
 *  * Bundling ~400 MB of GGUF weights in the APK would (a) blow past every store limit,
 *    (b) put binary blobs in the repo, which the brief forbids, and (c) make the APK
 *    impossible to build from source without a 400 MB download.
 *  * llama.cpp needs a native JNI build for arm64-v8a, armeabi-v7a **and** x86_64 so that
 *    emulators and CI can run it. That is a real, separate piece of work (Phase 3).
 *
 * So v5.0.0 ships the seam plus a fully functional, zero-dependency coach that does the
 * three jobs the brief actually describes (pre-urge nudge, walk-through, learn what worked).
 * A contributor can drop a llama.cpp-backed [LlmEngine] implementation in without touching
 * any UI: the app asks [CoachEngine] for guidance, and [CoachEngine] consults [engine]
 * first and the heuristic script second. See docs/AI_COACH.md for the exact drop-in recipe
 * (model file name, quantisation, prompt template, and where to put the .so files).
 */
interface LlmEngine {
    /** True when a model file is present, loaded and safe to call. */
    val isReady: Boolean

    /** Short model identity for the settings screen, e.g. "Qwen2.5-0.5B-Instruct Q4_K_M". */
    val modelName: String?

    /**
     * Generates guidance grounded ONLY in the user's own plan and stats.
     * Implementations MUST NOT perform any I/O beyond the local model file.
     * [prompt] is pre-built by [PromptBuilder] so the system prompt can live in one place.
     */
    suspend fun complete(prompt: String, maxTokens: Int = 160): String?

    /** Releases native resources. */
    fun close() = Unit
}

/**
 * Default engine: no model, no native code. Every call falls through to [CoachScript].
 * This is what ships in v5.0.0 and it is deliberately a complete implementation of the
 * coach's *behaviour*, not a stub that answers "not available".
 */
class HeuristicCoach : LlmEngine {
    override val isReady: Boolean = true
    override val modelName: String? = null
    override suspend fun complete(prompt: String, maxTokens: Int): String? = null
}

/**
 * The documented integration point. A contributor implementing llama.cpp subclasses or
 * replaces this class; nothing else in the app changes.
 *
 * Implementation sketch (see docs/AI_COACH.md for the full version):
 *
 *   class LlamaCppEngine(private val modelPath: File) : LlmEngine {
 *       private val ctx = NativeLlama.load(modelPath.absolutePath, nCtx = 1024, threads = 4)
 *       override val isReady get() = ctx != 0L
 *       override val modelName = "Qwen2.5-0.5B-Instruct Q4_K_M"
 *       override suspend fun complete(prompt: String, maxTokens: Int) =
 *           withContext(Dispatchers.Default) { NativeLlama.generate(ctx, prompt, maxTokens) }
 *       override fun close() { NativeLlama.free(ctx) }
 *   }
 *
 * The `NativeLlama` object is the only new file; it wraps llama.cpp's C API with four
 * JNI functions (load, generate, free, tokens). Build it with CMake for the three ABIs.
 */
class LlmCoachStub : LlmEngine {
    override val isReady: Boolean = false
    override val modelName: String? = null
    override suspend fun complete(prompt: String, maxTokens: Int): String? = null
}

/**
 * PromptBuilder — keeps the coach's system prompt in one auditable place.
 *
 * The model is instructed to (1) never shame, (2) speak in short Bengali+English
 * sentences, (3) ground every reply in the user's own plan, and (4) refuse to invent
 * facts about the user. Those rules are also repeated in code review docs.
 */
object PromptBuilder {
    val SYSTEM_PROMPT: String = """
        You are a calm recovery coach inside a private phone app.
        Rules:
        - Never shame, guilt-trip, or moralise. Never mention sin, weakness, or willpower.
        - Use short sentences. A tired person is reading this.
        - Reply in both Bengali and English, clearly separated.
        - Only use the plan and statistics given to you. Do not invent details about the user.
        - Offer one small next step, never a lecture.
        - If the user mentions self-harm or crisis, gently suggest contacting local emergency services or a trusted person.
    """.trimIndent()

    fun preUrge(plan: Plan, insights: CoachInsights, language: AppLanguage): String = buildString {
        appendLine(SYSTEM_PROMPT)
        appendLine()
        appendLine("Plan action: ${plan.whenThen}")
        appendLine("User's own reason (private, quote only if helpful): ${plan.values}")
        appendLine("Usual urge windows (hour ranges): ${insights.urgentWindows.joinToString { CoachModel.describeWindow(it) }}")
        appendLine("Best-working action so far: ${insights.bestIntervention ?: "unknown"}")
        appendLine("Language preference: ${language.code}")
        appendLine()
        append("Write one gentle reminder, at most 40 words, about the plan.")
    }

    fun duringUrge(plan: Plan, insights: CoachInsights, language: AppLanguage): String = buildString {
        appendLine(SYSTEM_PROMPT)
        appendLine()
        appendLine("The user is having an urge right now.")
        appendLine("Plan action: ${plan.whenThen}")
        appendLine("Best-working action so far: ${insights.bestIntervention ?: "unknown"}")
        appendLine("Language preference: ${language.code}")
        appendLine()
        append("Give the first small step only. At most 25 words. Calm.")
    }
}
