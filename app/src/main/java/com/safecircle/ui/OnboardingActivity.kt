package com.safecircle.ui

import android.Manifest
import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.safecircle.R
import com.safecircle.circle.CircleManager
import com.safecircle.coach.CoachScheduler
import com.safecircle.core.AppLanguage
import com.safecircle.core.PairingPayload
import com.safecircle.core.SettingsKeys
import com.safecircle.core.withLanguage
import com.safecircle.data.CircleRepository
import com.safecircle.circle.Pairing
import com.safecircle.security.DnsEnforcer
import com.safecircle.security.FamilyResolver
import com.safecircle.security.GuardianService
import com.safecircle.security.PinGate
import com.safecircle.security.SafeCircleDeviceAdmin
import com.safecircle.security.BuddyPinStore
import com.safecircle.core.SystemClock

/**
 * Onboarding — six steps.
 *
 * Step order is deliberate: the pin step cannot be reached without a circle, the
 * permission step cannot be reached without a buddy PIN, and the app does not start the
 * guardian until all of that is done. Anyone can walk the flow and see the lock settle
 * into place.
 */
class OnboardingActivity : AppCompatActivity() {

    private lateinit var repo: CircleRepository
    private lateinit var manager: CircleManager
    private var step = 0
    private var pairing: PairingPayload? = null

    private lateinit var steps: List<View>
    private lateinit var progress: android.widget.ProgressBar
    private lateinit var btnNext: Button
    private lateinit var tvSkip: TextView

    private val scanLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        val raw = result.data?.getStringExtra(ScannerActivity.EXTRA_RESULT) ?: return@registerForActivityResult
        val payload = Pairing.decodePairing(raw)
        if (payload == null) {
            Toast.makeText(this, R.string.qr_invalid, Toast.LENGTH_LONG).show()
            return@registerForActivityResult
        }
        manager.joinCircle(payload)
        goTo(STEP_PIN)
    }

    private val notifLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun attachBaseContext(newBase: android.content.Context) {
        val repo = CircleRepository(newBase)
        val lang = AppLanguage.fromCode(repo.settings.get(SettingsKeys.LANGUAGE))
        super.attachBaseContext(newBase.withLanguage(lang))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_onboarding)
        repo = CircleRepository(this)
        manager = CircleManager(this)

        progress = findViewById(R.id.progress)
        btnNext = findViewById(R.id.btnNext)
        tvSkip = findViewById(R.id.tvSkip)
        steps = listOf(
            findViewById(R.id.stepWelcome),
            findViewById(R.id.stepLanguage),
            findViewById(R.id.stepCircle),
            findViewById(R.id.stepPair),
            findViewById(R.id.stepPin),
            findViewById(R.id.stepPermissions),
        )

        findViewById<Button>(R.id.btnLangEn).setOnClickListener { setLanguage(AppLanguage.ENGLISH) }
        findViewById<Button>(R.id.btnLangBn).setOnClickListener { setLanguage(AppLanguage.BENGALI) }
        findViewById<Button>(R.id.btnPairScan).setOnClickListener {
            scanLauncher.launch(Intent(this, ScannerActivity::class.java))
        }

        findViewById<Button>(R.id.btnNotifications).setOnClickListener {
            if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        findViewById<Button>(R.id.btnDns).setOnClickListener { applyDns() }
        findViewById<Button>(R.id.btnAdmin).setOnClickListener { requestAdmin() }
        findViewById<Button>(R.id.btnAccessibility).setOnClickListener {
            startActivity(Intent(this, ShieldConsentActivity::class.java))
        }
        findViewById<Button>(R.id.btnOverlay).setOnClickListener {
            runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
        }

        btnNext.setOnClickListener { onNext() }
        tvSkip.setOnClickListener {
            when (step) {
                STEP_LANGUAGE -> goTo(STEP_CIRCLE)
                STEP_PERMISSIONS -> finishSetup()
                else -> Unit
            }
        }
        goTo(STEP_WELCOME)
    }

    private fun setLanguage(language: AppLanguage) {
        repo.settings.put(SettingsKeys.LANGUAGE, language.code)
        recreate()
    }

    private fun goTo(target: Int) {
        step = target
        steps.forEachIndexed { i, v -> v.visibility = if (i == target) View.VISIBLE else View.GONE }
        progress.progress = target + 1
        tvSkip.visibility = if (target == STEP_LANGUAGE || target == STEP_PERMISSIONS) View.VISIBLE else View.GONE
        btnNext.text = when (target) {
            STEP_WELCOME -> getString(R.string.continue_label)
            STEP_LANGUAGE -> getString(R.string.continue_label)
            STEP_CIRCLE -> getString(R.string.onb_create_circle)
            STEP_PAIR -> getString(R.string.continue_label)
            STEP_PIN -> getString(R.string.save)
            STEP_PERMISSIONS -> getString(R.string.onb_finish)
            else -> getString(R.string.done)
        }
        if (target == STEP_PAIR) showPairing()
    }

    private fun onNext() {
        when (step) {
            STEP_WELCOME -> goTo(STEP_LANGUAGE)
            STEP_LANGUAGE -> goTo(STEP_CIRCLE)
            STEP_CIRCLE -> createOrJoin()
            STEP_PAIR -> goTo(STEP_PIN)
            STEP_PIN -> savePin()
            STEP_PERMISSIONS -> finishSetup()
        }
    }

    /** Creates the circle (if the user has not scanned one) and shows the pairing QR. */
    private fun createOrJoin() {
        val myName = findViewById<EditText>(R.id.etMyName).text?.toString()?.trim().orEmpty()
            .ifBlank { "Me" }
        val circleName = findViewById<EditText>(R.id.etCircleName).text?.toString()?.trim().orEmpty()
            .ifBlank { getString(R.string.onb_circle_hint) }
        if (pairing == null) {
            pairing = manager.createCircle(circleName, myName)
        } else {
            repo.circles.setSelf(repo.circles.selfMemberId() ?: "", myName)
        }
        goTo(STEP_PAIR)
    }

    private fun showPairing() {
        val p = pairing ?: return
        val encoded = Pairing.encodePairing(p)
        val size = resources.getDimensionPixelSize(R.dimen.qr_size)
        QrCode.render(encoded, size)?.let { bmp ->
            findViewById<ImageView>(R.id.ivQr).setImageBitmap(bmp)
        }
        findViewById<TextView>(R.id.tvPairCode).text = encoded
    }

    private fun savePin() {
        val pin = findViewById<EditText>(R.id.etPin).text?.toString().orEmpty()
        val confirm = findViewById<EditText>(R.id.etPinConfirm).text?.toString().orEmpty()
        val error = findViewById<TextView>(R.id.tvPinError)
        if (!com.safecircle.security.PinHasher.isAcceptable(com.safecircle.security.PinHasher.normaliseDigits(pin))) {
            error.setText(R.string.onb_pin_too_short)
            return
        }
        if (pin != confirm) {
            error.setText(R.string.onb_pin_mismatch)
            return
        }
        val circleId = manager.activeCircle()?.id ?: run {
            error.setText(R.string.error_generic)
            return
        }
        if (!manager.setBuddyPin(pin, circleId)) {
            error.setText(R.string.error_generic)
            return
        }
        error.text = ""
        findViewById<EditText>(R.id.etPin).setText("")
        findViewById<EditText>(R.id.etPinConfirm).setText("")
        Toast.makeText(this, R.string.onb_pin_saved, Toast.LENGTH_LONG).show()
        goTo(STEP_PERMISSIONS)
    }

    private fun applyDns() {
        val gate = PinGate(BuddyPinStore(this), SystemClock)
        val enforcer = DnsEnforcer(this, gate)
        val resolver = FamilyResolver.fromId(repo.settings.get(SettingsKeys.RESOLVER))
        when (enforcer.applyProtection(resolver)) {
            DnsEnforcer.ApplyResult.ManualRequired -> {
                Toast.makeText(this, R.string.protect_dns_manual, Toast.LENGTH_LONG).show()
                runCatching { startActivity(enforcer.manualSettingsIntent()) }
            }
            else -> Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show()
        }
    }

    private fun requestAdmin() {
        val dpm = getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val component = ComponentName(this, SafeCircleDeviceAdmin::class.java)
        if (dpm.isAdminActive(component)) return
        runCatching {
            startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component)
                putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, getString(R.string.onb_perm_admin_body))
            })
        }
    }

    private fun finishSetup() {
        repo.settings.putBoolean(SettingsKeys.ONBOARDED, true)
        repo.settings.putBoolean(SettingsKeys.GUARDIAN_RUNNING, true)
        GuardianService.start(this)
        CoachScheduler.scheduleFromPattern(this)
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    companion object {
        const val STEP_WELCOME = 0
        const val STEP_LANGUAGE = 1
        const val STEP_CIRCLE = 2
        const val STEP_PAIR = 3
        const val STEP_PIN = 4
        const val STEP_PERMISSIONS = 5
    }
}
