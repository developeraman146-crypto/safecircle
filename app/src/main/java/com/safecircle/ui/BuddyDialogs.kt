package com.safecircle.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.safecircle.R
import com.safecircle.data.CircleRepository

/**
 * Buddy-facing helpers shared by the home screen, the urge screen, the buddy tab and the
 * widget.
 *
 * "Call my buddy" is deliberately the simplest possible action. The app never reads the
 * contacts database: if the user chose to store a buddy number (More → buddy), the dialer
 * opens prefilled; otherwise the SMS chooser opens with a neutral, pre-written line.
 * Either way, the user still presses send. Nothing is sent automatically.
 */
object BuddyDialogs {

    const val KEY_BUDDY_NUMBER = "buddy_number"

    fun callBuddy(context: Context) {
        val repo = CircleRepository(context)
        val number = repo.settings.get(KEY_BUDDY_NUMBER)

        if (!number.isNullOrBlank()) {
            start(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
            return
        }

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.home_call_buddy)
            .setMessage(R.string.buddy_call_no_number)
            .setPositiveButton(R.string.buddy_call_choice) { _, _ ->
                val sms = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))
                    .putExtra("sms_body", context.getString(R.string.buddy_call_default_message))
                start(context, sms)
            }
            .setNeutralButton(R.string.buddy_call_save_number) { _, _ ->
                PromptDialogs.askBuddyNumber(context)
            }
            .setNegativeButton(R.string.not_now, null)
            .show()
    }

    private fun start(context: Context, intent: Intent) {
        runCatching {
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, R.string.error_generic, Toast.LENGTH_SHORT).show()
        }
    }
}
