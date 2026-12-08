package com.safecircle.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.safecircle.R
import com.safecircle.coach.CoachEngine
import com.safecircle.core.AppLanguage
import com.safecircle.core.Dates
import com.safecircle.core.Intervention
import com.safecircle.core.SettingsKeys
import com.safecircle.data.CircleRepository
import com.safecircle.domain.MicroExercises

/**
 * Home — the daily loop.
 *
 * All reads are local and cheap; nothing here needs a background thread except the coach
 * line, which is a pure function over at most 500 rows.
 */
class HomeFragment : Fragment(R.layout.fragment_home) {

    private lateinit var repo: CircleRepository

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_home, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        repo = CircleRepository(requireContext())

        view.findViewById<Button>(R.id.btnUrge).setOnClickListener {
            startActivity(Intent(requireContext(), UrgeMomentActivity::class.java))
        }
        view.findViewById<Button>(R.id.btnEditPlan).setOnClickListener { PlanDialog.show(requireContext()) { reload() } }
        view.findViewById<Button>(R.id.btnExerciseDone).setOnClickListener { markExerciseDone() }
        view.findViewById<Button>(R.id.btnCallBuddy).setOnClickListener { BuddyDialogs.callBuddy(requireContext()) }

        reload()
    }

    fun reload() {
        if (!isAdded) return
        val v = view ?: return
        val language = AppLanguage.fromCode(repo.settings.get(SettingsKeys.LANGUAGE))

        // Greeting
        val self = repo.circles.selfName()
        v.findViewById<TextView>(R.id.tvGreeting).text =
            if (self.isBlank() || self == "Me") getString(R.string.home_greeting_anon)
            else getString(R.string.home_greeting, self)

        // Streak
        val streak = repo.circles.selfMemberId()?.let { repo.streaks.current(it) } ?: 0
        v.findViewById<TextView>(R.id.tvStreak).text = streak.toString()
        v.findViewById<TextView>(R.id.tvStreakUnit).text =
            if (streak == 0) getString(R.string.home_streak_zero) else getString(R.string.home_streak_unit)

        // Exercise
        val exercise = MicroExercises.forToday()
        val today = Dates.today(java.time.ZoneId.systemDefault())
        v.findViewById<TextView>(R.id.tvExercise).text = exercise.en
        v.findViewById<TextView>(R.id.tvExerciseBn).text = exercise.bn
        val done = repo.exercises.isDone(today)
        v.findViewById<View>(R.id.btnExerciseDone).visibility = if (done) View.GONE else View.VISIBLE
        v.findViewById<View>(R.id.tvExerciseDone).visibility = if (done) View.VISIBLE else View.GONE

        // Plan
        val plan = repo.plan.get()
        val action = Intervention.byKey(plan.whenThen)
        v.findViewById<TextView>(R.id.tvPlan).text =
            getString(R.string.home_plan_when, if (language == AppLanguage.BENGALI) action.titleBn else action.titleEn)

        // Coach line
        val coach = CoachEngine(repo.urges, repo.plan).topPatternLine()
        v.findViewById<TextView>(R.id.tvCoach).text = coach ?: getString(R.string.home_coach_empty)
    }

    private fun markExerciseDone() {
        val today = Dates.today(java.time.ZoneId.systemDefault())
        val exercise = MicroExercises.forDay(today)
        repo.exercises.markDone(today, exercise.id, System.currentTimeMillis())
        reload()
    }
}
