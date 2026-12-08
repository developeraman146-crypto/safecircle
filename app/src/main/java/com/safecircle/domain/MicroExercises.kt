package com.safecircle.domain

import com.safecircle.core.AppLanguage
import com.safecircle.core.Dates
import com.safecircle.core.MicroExercise

/**
 * The daily 30-second micro-exercise.
 *
 * Three kinds, exactly as the brief asks:
 *   RECALL — a question that brings the user's own plan/why back to mind
 *   ACTION — one tiny physical act
 *   PLAN   — a two-line "if X, then Y" rehearsal
 *
 * Why a fixed list with a deterministic pick instead of generated content: the coach must
 * work with no model file, no network, and no surprises. The rotation is stable per day,
 * so the same day shows the same exercise on every launch, and every contributor reviewing
 * a string change knows exactly which day it will appear on.
 */
object MicroExercises {

    val ALL: List<MicroExercise> = listOf(
        MicroExercise("r_water", MicroExercise.Kind.RECALL,
            en = "What is your one step when an urge comes?",
            bn = "তাড়না এলে আপনার একটাই ধাপ কী?"),
        MicroExercise("a_stand", MicroExercise.Kind.ACTION,
            en = "Stand up and roll your shoulders back. That's the whole thing.",
            bn = "দাঁড়িয়ে কাঁধ পেছনে ঘোরান। ব্যস, এটুকুই।"),
        MicroExercise("p_night", MicroExercise.Kind.PLAN,
            en = "If it's late and I reach for my phone, then I put it face-down and take 3 breaths.",
            bn = "যদি রাত হয় আর আমি ফোন হাতে নিই, তাহলে ফোনটা মুখ নিচু করে রাখব আর ৩ বার শ্বাস নেব।"),
        MicroExercise("r_why", MicroExercise.Kind.RECALL,
            en = "Say your why out loud, once. Just for you.",
            bn = "আপনার কারণটা একবার মুখে বলুন। শুধু নিজের জন্য।"),
        MicroExercise("a_water", MicroExercise.Kind.ACTION,
            en = "Drink a glass of water, slowly.",
            bn = "এক গ্লাস পানি পান করুন, ধীরে।"),
        MicroExercise("p_buddy", MicroExercise.Kind.PLAN,
            en = "If it gets heavy, then I message my buddy one word: \"hey\".",
            bn = "যদি কঠিন হয়, তাহলে বন্ধুকে এক শব্দে লিখব: \"হেই\"।"),
        MicroExercise("r_trigger", MicroExercise.Kind.RECALL,
            en = "Which feeling shows up just before the urge for you?",
            bn = "তাড়নার ঠিক আগে আপনার কোন অনুভূতিটা আসে?"),
        MicroExercise("a_window", MicroExercise.Kind.ACTION,
            en = "Look out of a window for 20 seconds. Let your eyes rest far away.",
            bn = "২০ সেকেন্ড জানালা দিয়ে তাকান। চোখকে দূরে বিশ্রাম দিন।"),
        MicroExercise("p_phone", MicroExercise.Kind.PLAN,
            en = "If I wake up reaching for my phone, then I drink water first.",
            bn = "যদি ঘুম থেকে উঠে ফোন ধরতে যাই, তাহলে আগে পানি খাব।"),
        MicroExercise("r_best", MicroExercise.Kind.RECALL,
            en = "What worked best for you last week?",
            bn = "গত সপ্তাহে আপনার জন্য সবচেয়ে ভালো কাজ করেছে কী?"),
        MicroExercise("a_cold", MicroExercise.Kind.ACTION,
            en = "Splash cold water on your face — the classic for a reason.",
            bn = "মুখে ঠান্ডা পানি দিন — কারণ ছাড়াই ক্লাসিক।"),
        MicroExercise("p_morning", MicroExercise.Kind.PLAN,
            en = "If tomorrow morning feels heavy, then I start with one small step, not a big promise.",
            bn = "যদি কাল সকাল ভারী লাগে, তাহলে বড় প্রতিশ্রুতি নয় — একটাই ছোট ধাপ শুরু করব।"),
        MicroExercise("r_future", MicroExercise.Kind.RECALL,
            en = "Picture the version of you a year from now. What do they thank you for?",
            bn = "এক বছর পরের আপনি কেমন হবেন, ভাবুন। তিনি আপনাকে কীসের জন্য ধন্যবাদ দেবেন?"),
        MicroExercise("a_walk", MicroExercise.Kind.ACTION,
            en = "Walk to the next room and back. Slowly.",
            bn = "পাশের ঘরে গিয়ে ফিরে আসুন। ধীরে।"),
    )

    /** Deterministic pick for a given day: stable, auditable, and different every day. */
    fun forDay(day: String): MicroExercise {
        val idx = (day.hashCode().toLong() and 0x7fffffff).rem(ALL.size.toLong()).toInt()
        return ALL[idx]
    }

    fun forToday(zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): MicroExercise =
        forDay(Dates.today(zone))

    fun text(exercise: MicroExercise, language: AppLanguage): String =
        if (language == AppLanguage.BENGALI) exercise.bn else exercise.en
}
