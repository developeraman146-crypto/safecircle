package com.safecircle.ui

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.safecircle.R
import com.safecircle.core.SettingsKeys
import com.safecircle.data.CircleRepository

/**
 * Accessibility disclosure.
 *
 * Play Store policy (and basic decency) require an explicit, plain-language disclosure
 * *before* an accessibility service is enabled, plus a link to the system toggle. This
 * screen is that disclosure. It is deliberately not skippable with a hidden "don't ask
 * again" — the text must be read once per install.
 */
class ShieldConsentActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_shield_consent)

        findViewById<Button>(R.id.btnAgree).setOnClickListener {
            CircleRepository(this).settings.putBoolean(SettingsKeys.SHIELD_CONSENT, true)
            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            finish()
        }
        findViewById<Button>(R.id.btnCancelShield).setOnClickListener { finish() }
    }
}
