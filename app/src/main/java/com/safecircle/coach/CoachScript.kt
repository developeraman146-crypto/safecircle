package com.safecircle.coach

import com.safecircle.core.Bi
import com.safecircle.core.CoachInsights
import com.safecircle.core.Feeling
import com.safecircle.core.Intervention
import com.safecircle.core.Plan

/**
 * CoachScript — the words the coach uses, in calm Bengali + English.
 *
 * Copy principles (enforced by review, and by CoachScriptTest):
 *  * Never shames. There is no "you failed", no "again?", no "should".
 *  * Never moralises. No talk of sin, weakness, or willpower.
 *  * Speaks in short, concrete sentences. A 2am brain cannot parse long ones.
 *  * Uses the user's OWN words ([Plan.values]) as motivation, and only when they exist.
 *  * Speaks both languages so it is useful regardless of which one the user reads.
 *
 * This is the "heuristic coach" — deterministic and always available. It is also the
 * fallback when no on-device LLM file is present. See [LlmCoachStub] and docs/AI_COACH.md.
 */
object CoachScript {

    /** Pre-urge nudge. Sent shortly before the user's usual window. */
    fun preUrgeNudge(plan: Plan, insights: CoachInsights, windowText: String?): String {
        val action = Intervention.byKey(plan.whenThen).titleEn
        val actionBn = Intervention.byKey(plan.whenThen).titleBn
        val lines = buildList {
            if (windowText != null) {
                add(Bi(
                    "Your usual time is coming up around $windowText.",
                    "আপনার সাধারণ সময় $windowText-এর দিকে আসছে।",
                ).dual())
            } else {
                add(Bi("Checking in — how are you doing?", "খোঁজ নিচ্ছি — আপনি কেমন আছেন?").dual())
            }
            add(Bi(
                "Your plan: $action. That's it. One small step.",
                "আপনার পরিকল্পনা: $actionBn। ব্যস, একটাই ছোট ধাপ।",
            ).dual())
            if (plan.callBuddyEnabled) {
                add(Bi("If it feels heavy, call your buddy. No explanation needed.", "যদি কঠিন লাগে, বন্ধুকে কল করুন। কিছু বোঝাতে হবে না।").dual())
            }
        }
        return lines.joinToString("\n\n")
    }

    /**
     * The in-the-moment walk-through, step by step. Each step is small enough to do
     * while everything feels loud. [step] is 0-based.
     */
    fun duringUrgeSteps(plan: Plan, insights: CoachInsights): List<CoachStep> {
        val chosen = Intervention.byKey(insights.bestIntervention ?: plan.whenThen)
        val steps = buildList {
            add(CoachStep(
                Bi("Pause. Put the phone face-down for a moment.", "একটু থামুন। ফোনটা এক মুহূর্তের জন্য মুখ নিচু করে রাখুন।"),
                seconds = 10,
            ))
            add(CoachStep(
                Bi("Breathe in for 4, out for 6. Three times.", "৪ গুনে শ্বাস নিন, ৬ গুনে ছাড়ুন। তিনবার।"),
                seconds = 30,
            ))
            add(CoachStep(
                Bi("Now your step: ${chosen.titleEn}.", "এখন আপনার ধাপ: ${chosen.titleBn}।"),
                seconds = 20,
            ))
            add(CoachStep(
                Bi(
                    "The urge is a wave. It rises, peaks, and falls. You only need to ride it for a few minutes.",
                    "তাড়না একটা ঢেউয়ের মতো। উঠবে, চূড়ায় যাবে, তারপর নেমে যাবে। কয়েক মিনিট টিকে থাকলেই হবে।",
                ),
                seconds = 15,
            ))
            if (plan.callBuddyEnabled) {
                add(CoachStep(
                    Bi("Want company? Tap \"Call my buddy\". You don't have to say why.", "সঙ্গ চান? \"বন্ধুকে কল করুন\" চাপুন। কারণ বলতে হবে না।"),
                    seconds = 10,
                    offersCallBuddy = true,
                ))
            }
            if (plan.values.isNotBlank()) {
                add(CoachStep(
                    Bi("You wrote this down: \"${plan.values}\"", "আপনি লিখে রেখেছিলেন: \"${plan.values}\""),
                    seconds = 10,
                ))
            }
        }
        return steps
    }

    /** After the moment. Gentle, specific, no scorekeeping in the wording. */
    fun afterCare(plan: Plan, delayed: Boolean, streak: Int): String = buildList {
        if (delayed) {
            add(Bi(
                "You rode it out. That's the whole win.",
                "আপনি ঢেউটা পার করেছেন। এটাই জয়।",
            ).dual())
            add(Bi("$streak in a row. Noted, quietly, just for you.", "টানা $streak বার। শুধু আপনার জন্য মনে রাখা হলো।").dual())
        } else {
            add(Bi(
                "That was a hard moment. It says nothing about who you are.",
                "ওটা একটা কঠিন মুহূর্ত ছিল। এতে আপনার সম্পর্কে কিছুই বোঝায় না।",
            ).dual())
            add(Bi(
                "Your best is still there. Tomorrow starts the same way it always does: one small step.",
                "আপনার সেরাটা এখনো আছে। কালও শুরুটা একই — একটাই ছোট ধাপ।",
            ).dual())
        }
        if (plan.values.isNotBlank()) {
            add(Bi("Remember your why: \"${plan.values}\"", "আপনার কারণ মনে রাখুন: \"${plan.values}\"").dual())
        }
    }.joinToString("\n\n")

    /** Short line under the "I did it" button. */
    fun didItFeedback(streak: Int): Bi = Bi(
        "Nice. $streak in a row — you're building something.",
        "দারুণ। টানা $streak বার — আপনি কিছু একটা গড়ছেন।",
    )

    /** What the user's top trigger means, said gently and without diagnosis. */
    fun triggerInsight(feeling: Feeling, probability: Double): Bi? {
        // Only speak when the pattern is strong enough to be useful, never on a hunch.
        if (probability < CoachModel.TRIGGER_CONFIDENCE) return null
        val name = feeling.name.lowercase()
        return Bi(
            "A pattern, just for you: when you feel $name, the urge often follows. Knowing that is a small superpower — next time you notice the feeling, start your step early.",
            "শুধু আপনার জন্য একটা প্যাটার্ন: $name লাগলে প্রায়ই তাড়নাটা আসে। এটা জানা ছোট একটা সুপারপাওয়ার — পরের বার অনুভূতিটা টের পেলেই আগেভাগে ধাপটা শুরু করুন।",
        )
    }
}

/** One step of the in-the-moment script. */
data class CoachStep(
    val text: Bi,
    val seconds: Int,
    val offersCallBuddy: Boolean = false,
)
