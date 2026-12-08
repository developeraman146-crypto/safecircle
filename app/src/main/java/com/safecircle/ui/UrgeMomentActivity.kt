package com.safecircle.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.safecircle.R
import com.safecircle.coach.CoachEngine
import com.safecircle.coach.CoachStep
import com.safecircle.core.AppLanguage
import com.safecircle.core.Feeling
import com.safecircle.core.SettingsKeys
import com.safecircle.core.UrgeMoment
import com.safecircle.data.CircleRepository

/**
 * The urge moment. This screen is the reason the app exists, so it is designed backwards
 * from the worst possible moment:
 *
 *   * every target is a full-width button, never a small icon
 *   * there is no "are you sure" anywhere — taps are final and gentle
 *   * closing is always possible ("I am okay now"); the app never traps
 *   * nothing is sent anywhere; the log line is written locally on completion
 *
 * Flow: feeling -> coach steps (with "I did it" always visible) -> after-care.
 */
class UrgeMomentActivity : AppCompatActivity() {

    private lateinit var repo: CircleRepository
    private lateinit var moment: UrgeMoment
    private var feeling: Feeling? = null
    private var stepIndex = 0
    private var steps: List<CoachStep> = emptyList()
    private val handler = Handler(Looper.getMainLooper())
    private var breathRunning = false

    private lateinit var stateFeeling: View
    private lateinit var stateCoach: View
    private lateinit var stateAfter: View
    private lateinit var tvStep: TextView
    private lateinit var tvBreath: TextView
    private lateinit var btnNext: Button
    private lateinit var tvAfter: TextView
    private lateinit var tvAfterStreak: TextView
    private lateinit var noteBox: View
    private lateinit var etNote: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_urge_moment)

        repo = CircleRepository(this)
        moment = UrgeMoment(repo)
        val language = AppLanguage.fromCode(repo.settings.get(SettingsKeys.LANGUAGE))

        stateFeeling = findViewById(R.id.stateFeeling)
        stateCoach = findViewById(R.id.stateCoach)
        stateAfter = findViewById(R.id.stateAfter)
        tvStep = findViewById(R.id.tvCoachStep)
        tvBreath = findViewById(R.id.tvBreath)
        btnNext = findViewById(R.id.btnStepNext)
        tvAfter = findViewById(R.id.tvAfter)
        tvAfterStreak = findViewById(R.id.tvAfterStreak)
        noteBox = findViewById(R.id.noteBox)
        etNote = findViewById(R.id.etNote)

        moment.noteOpened(System.currentTimeMillis())

        bindFeeling(R.id.btnBored, Feeling.BORED)
        bindFeeling(R.id.btnLonely, Feeling.LONELY)
        bindFeeling(R.id.btnStressed, Feeling.STRESSED)
        bindFeeling(R.id.btnTired, Feeling.TIRED)
        bindFeeling(R.id.btnAngry, Feeling.ANGRY)
        bindFeeling(R.id.btnSad, Feeling.SAD)

        findViewById<Button>(R.id.btnDidIt).setOnClickListener { completeDelayed() }
        findViewById<Button>(R.id.btnPassed).setOnClickListener { completeAs(com.safecircle.core.Outcome.PASSED) }
        findViewById<Button>(R.id.btnSlipped).setOnClickListener { completeAs(com.safecircle.core.Outcome.SLIPPED) }
        findViewById<Button>(R.id.btnCallBuddy).setOnClickListener { BuddyDialogs.callBuddy(this) }
        findViewById<Button>(R.id.btnCloseAfter).setOnClickListener { finish() }

        btnNext.setOnClickListener { advanceStep() }

        // The coach speaks in both languages on this screen, by design.
        steps = CoachEngine(repo.urges, repo.plan).duringUrgeSteps()
        if (steps.isNotEmpty()) tvStep.text = steps[0].text.dual()
        if (steps.size > 2) tvBreath.visibility = View.VISIBLE
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun bindFeeling(id: Int, f: Feeling) {
        findViewById<Button>(id).setOnClickListener {
            feeling = f
            stateFeeling.visibility = View.GONE
            stateCoach.visibility = View.VISIBLE
            noteBox.visibility = View.VISIBLE
        }
    }

    private fun advanceStep() {
        if (stepIndex + 1 < steps.size) {
            stepIndex++
            tvStep.text = steps[stepIndex].text.dual()
            if (stepIndex == steps.size - 1) btnNext.text = getString(R.string.close)
        } else {
            // Walking the steps without answering is a fine outcome; log it as passed-on-its-own
            // only if the user explicitly taps that button. Here we just stay put.
            btnNext.text = getString(R.string.close)
        }
        if (steps.getOrNull(stepIndex)?.seconds == 30 && !breathRunning) startBreathing()
    }

    /** A calm 4-in / 6-out visual, no sound, no vibration. */
    private fun startBreathing() {
        breathRunning = true
        tvBreath.visibility = View.VISIBLE
        var inhale = true
        val runnable = object : Runnable {
            override fun run() {
                if (!breathRunning) return
                tvBreath.text = getString(if (inhale) R.string.urge_breath_in else R.string.urge_breath_out)
                tvBreath.animate().scaleX(if (inhale) 1.15f else 0.9f).scaleY(if (inhale) 1.15f else 0.9f)
                    .setDuration(if (inhale) 4000 else 6000).start()
                inhale = !inhale
                handler.postDelayed(this, if (inhale) 6000 else 4000)
            }
        }
        handler.post(runnable)
    }

    private fun completeDelayed() {
        val f = feeling ?: Feeling.BORED
        val result = moment.didIt(f, System.currentTimeMillis())
        val plan = repo.plan.get()
        showAfter(
            after = CoachEngine(repo.urges, repo.plan).afterCare(delayed = true, streak = result.streak),
            streak = result.streak,
            delayed = true,
            plan = plan,
        )
    }

    private fun completeAs(outcome: com.safecircle.core.Outcome) {
        val f = feeling ?: Feeling.BORED
        val action = repo.plan.get().whenThen
        val note = etNote.text?.toString()?.takeIf { it.isNotBlank() }
        moment.complete(f, action, outcome, note, System.currentTimeMillis())
        val streak = moment.currentStreak()
        showAfter(
            after = CoachEngine(repo.urges, repo.plan).afterCare(delayed = outcome != com.safecircle.core.Outcome.SLIPPED, streak = streak),
            streak = streak,
            delayed = outcome != com.safecircle.core.Outcome.SLIPPED,
        )
    }

    private fun showAfter(after: String, streak: Int, delayed: Boolean, plan: com.safecircle.core.Plan? = null) {
        breathRunning = false
        handler.removeCallbacksAndMessages(null)
        stateFeeling.visibility = View.GONE
        stateCoach.visibility = View.GONE
        stateAfter.visibility = View.VISIBLE
        noteBox.visibility = View.GONE
        tvAfter.text = after
        tvAfterStreak.text = if (delayed) getString(R.string.urge_streak_now, streak) else ""
        tvAfterStreak.setCompoundDrawablesWithIntrinsicBounds(0, 0, 0, 0)
    }
}
