package com.safecircle.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.safecircle.R
import com.safecircle.core.Intervention
import com.safecircle.data.CircleRepository

/**
 * The "this app is resting right now" screen.
 *
 * Design rules, same as everywhere else in the 2am path:
 *  * no red, no warning triangle, no "blocked!" energy;
 *  * it says who set the rule and when it ends, so the user is not fighting a mystery;
 *  * it always offers the plan and the buddy, and lets the user go back immediately.
 */
class AppBlockedActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_app_blocked)

        val label = intent.getStringExtra(EXTRA_LABEL) ?: getString(R.string.app_blocked_generic_app)
        findViewById<TextView>(R.id.tvTitle).text = getString(R.string.app_blocked_title, label)
        findViewById<TextView>(R.id.tvBody).text = getString(R.string.app_blocked_body)

        val plan = CircleRepository(this).plan.get()
        val action = Intervention.byKey(plan.whenThen)
        findViewById<TextView>(R.id.tvPlan).text = getString(R.string.app_blocked_plan, action.titleEn)

        findViewById<Button>(R.id.btnPlan).setOnClickListener {
            startActivity(Intent(this, UrgeMomentActivity::class.java))
            finish()
        }
        findViewById<Button>(R.id.btnBuddy).setOnClickListener { BuddyDialogs.callBuddy(this) }
        findViewById<Button>(R.id.btnBack).setOnClickListener { finish() }
    }

    companion object {
        const val EXTRA_PACKAGE = "package"
        const val EXTRA_LABEL = "label"
    }
}
