package com.safecircle.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.safecircle.R
import com.safecircle.core.AppLanguage
import com.safecircle.core.SettingsKeys
import com.safecircle.data.CircleRepository
import com.safecircle.core.withLanguage

/**
 * Main shell. One activity, four fragments, and a huge centre button.
 *
 * The activity also enforces the first-run gate: if no circle has been set up, the only
 * thing it starts is [OnboardingActivity].
 */
class MainActivity : AppCompatActivity() {

    private var current: Fragment? = null

    override fun attachBaseContext(newBase: android.content.Context) {
        // Apply the saved language before any resource is resolved.
        val repo = CircleRepository(newBase)
        val lang = AppLanguage.fromCode(repo.settings.get(SettingsKeys.LANGUAGE))
        super.attachBaseContext(newBase.withLanguage(lang))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val repo = CircleRepository(this)
        if (repo.circles.activeCircleId() == null) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_main)

        findViewById<LinearLayout>(R.id.navHome).setOnClickListener { show(HomeFragment(), ITEM_HOME) }
        findViewById<LinearLayout>(R.id.navProtect).setOnClickListener { show(ProtectFragment(), ITEM_PROTECT) }
        findViewById<LinearLayout>(R.id.navBuddy).setOnClickListener { show(BuddyFragment(), ITEM_BUDDY) }
        findViewById<LinearLayout>(R.id.navMore).setOnClickListener { show(MoreFragment(), ITEM_MORE) }
        findViewById<LinearLayout>(R.id.navUrge).setOnClickListener { openUrge() }

        if (savedInstanceState == null) show(HomeFragment(), ITEM_HOME)
    }

    override fun onResume() {
        super.onResume()
        // Refresh the visible fragment's state when returning from a settings screen.
        current?.let { refresh(it) }
    }

    private fun openUrge() {
        startActivity(Intent(this, UrgeMomentActivity::class.java))
    }

    private fun show(fragment: Fragment, item: Int) {
        current = fragment
        supportFragmentManager.beginTransaction()
            .replace(R.id.content, fragment)
            .commitAllowingStateLoss()
        highlight(item)
    }

    private fun refresh(fragment: Fragment) {
        when (fragment) {
            is HomeFragment -> fragment.reload()
            is ProtectFragment -> fragment.reload()
            is BuddyFragment -> fragment.reload()
            is MoreFragment -> fragment.reload()
        }
    }

    /** Quiet highlight: the active tab is bold and teal, the rest are muted. */
    private fun highlight(item: Int) {
        val ids = intArrayOf(ITEM_HOME, ITEM_PROTECT, ITEM_BUDDY, ITEM_MORE)
        for (id in ids) {
            val row = findViewById<LinearLayout>(id) ?: continue
            val active = id == item
            val label = row.getChildAt(1) as? android.widget.TextView ?: continue
            label.setTextColor(
                if (active) getColor(R.color.sc_primary) else getColor(R.color.sc_on_surface_variant),
            )
            label.setTypeface(null, if (active) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }
        // The urge button always stays emphasised: it is the one you need at 2am.
    }

    companion object {
        // NOT `const`: R.id values are generated integers, not compile-time constants,
        // and `const val` would fail to compile. (@JvmField keeps them cheap.)
        @JvmField val ITEM_HOME = R.id.navHome
        @JvmField val ITEM_PROTECT = R.id.navProtect
        @JvmField val ITEM_BUDDY = R.id.navBuddy
        @JvmField val ITEM_MORE = R.id.navMore
    }
}
