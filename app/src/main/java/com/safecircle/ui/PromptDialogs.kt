package com.safecircle.ui

import android.content.Context
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.safecircle.R
import com.safecircle.data.CircleRepository

/**
 * Small text-entry dialogs. Each one is a single question, and each says why it is asking.
 */
object PromptDialogs {

    fun askBuddyNumber(context: Context) {
        val input = EditText(context).apply {
            hint = context.getString(R.string.buddy_number_hint)
            inputType = android.text.InputType.TYPE_CLASS_PHONE
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
            minHeight = context.resources.getDimensionPixelSize(R.dimen.touch_min)
        }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.buddy_number_title)
            .setMessage(R.string.buddy_number_body)
            .setView(wrap(context, input))
            .setPositiveButton(R.string.save) { _, _ ->
                val raw = input.text?.toString()?.trim().orEmpty()
                if (raw.isEmpty()) return@setPositiveButton
                CircleRepository(context).settings.put(BuddyDialogs.KEY_BUDDY_NUMBER, raw)
                Toast.makeText(context, R.string.saved, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** Sets the buddy's PIN on this phone. Only reachable from buddy-setup flows. */
    fun askBuddyPin(context: Context, onSet: () -> Unit) {
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (context.resources.displayMetrics.density * 20).toInt()
            setPadding(pad, pad, pad, 0)
        }
        val pin = EditText(context).apply {
            hint = context.getString(R.string.onb_pin_label)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
            minHeight = context.resources.getDimensionPixelSize(R.dimen.touch_min)
        }
        val confirm = EditText(context).apply {
            hint = context.getString(R.string.onb_pin_confirm)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
            minHeight = context.resources.getDimensionPixelSize(R.dimen.touch_min)
        }
        layout.addView(pin)
        layout.addView(confirm)

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.onb_pin_title)
            .setMessage(R.string.onb_pin_body)
            .setView(layout)
            .setPositiveButton(R.string.save) { _, _ ->
                val a = pin.text?.toString().orEmpty()
                val b = confirm.text?.toString().orEmpty()
                if (!com.safecircle.security.PinHasher.isAcceptable(com.safecircle.security.PinHasher.normaliseDigits(a))) {
                    Toast.makeText(context, R.string.onb_pin_too_short, Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                if (a != b) {
                    Toast.makeText(context, R.string.onb_pin_mismatch, Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val manager = com.safecircle.circle.CircleManager(context)
                val circleId = manager.activeCircle()?.id ?: ""
                if (manager.setBuddyPin(a, circleId)) {
                    Toast.makeText(context, R.string.onb_pin_saved, Toast.LENGTH_LONG).show()
                    onSet()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun wrap(context: Context, v: android.view.View): android.view.View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val pad = (context.resources.displayMetrics.density * 20).toInt()
        setPadding(pad, pad, pad, 0)
        addView(v)
    }
}
