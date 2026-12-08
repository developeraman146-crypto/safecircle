package com.safecircle.ui

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.safecircle.R
import com.safecircle.core.GateResult
import com.safecircle.security.PinGateProvider
import com.safecircle.security.PinGate

/**
 * The buddy-PIN gate screen.
 *
 * This screen is the only way any lock-sensitive action can proceed, and it is reached
 * from every such action (DNS change, guardian stop, admin deactivate, rule disable,
 * pin reset, buddy removal). It deliberately:
 *
 *   * shows no hint about the PIN (no length, no partial match, no "closest" feedback)
 *   * counts failures only on completed 4+ digit entries
 *   * shares one persisted rate limiter with [PinGate], so force-stopping the app to
 *     get extra attempts does not work
 *   * binds the unlock to the action it was launched for, single use, and the caller must
 *     re-check [PinGate.isUnlockedFor] before acting — the result alone is never trusted
 */
class LockActivity : AppCompatActivity() {

    private lateinit var gate: PinGate
    private val entry = StringBuilder()
    private var action: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_lock)

        // One gate for the whole process: the screen that asked for this lock must see
        // the unlock the moment it succeeds (see PinGateProvider).
        gate = PinGateProvider.get(this)

        // The action is bound at unlock time: a PIN entry for "stop guardian" cannot be
        // reused to disable DNS. See PinGate.PROTECTED_ACTIONS.
        action = intent.getStringExtra(EXTRA_ACTION)

        val pinDisplay = findViewById<TextView>(R.id.tvPinDisplay)
        val error = findViewById<TextView>(R.id.tvError)

        val keys = mapOf(
            R.id.btn0 to "0", R.id.btn1 to "1", R.id.btn2 to "2", R.id.btn3 to "3",
            R.id.btn4 to "4", R.id.btn5 to "5", R.id.btn6 to "6", R.id.btn7 to "7",
            R.id.btn8 to "8", R.id.btn9 to "9",
        )
        for ((id, digit) in keys) {
            findViewById<Button>(id).setOnClickListener {
                if (entry.length < 8) entry.append(digit)
                pinDisplay.text = "•".repeat(entry.length)
            }
        }
        findViewById<Button>(R.id.btnClear).setOnClickListener {
            if (entry.isNotEmpty()) entry.deleteCharAt(entry.length - 1)
            pinDisplay.text = "•".repeat(entry.length)
        }
        findViewById<Button>(R.id.btnOk).setOnClickListener {
            val pin = entry.toString()
            if (pin.length < 4) {
                error.setText(R.string.onb_pin_too_short)
                return@setOnClickListener
            }
            when (val result = gate.unlock(pin, action)) {
                GateResult.Unlocked -> {
                    setResult(RESULT_OK, intent)
                    finish()
                }
                is GateResult.Denied -> {
                    entry.clear()
                    pinDisplay.text = ""
                    error.text = when (result.reason) {
                        GateResult.Reason.NO_PIN_SET -> getString(R.string.lock_no_pin)
                        GateResult.Reason.COOLDOWN, GateResult.Reason.LOCKED_OUT ->
                            getString(R.string.lock_cooldown, result.waitSeconds)
                        else -> getString(R.string.lock_denied)
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_ACTION = "action"
    }
}
