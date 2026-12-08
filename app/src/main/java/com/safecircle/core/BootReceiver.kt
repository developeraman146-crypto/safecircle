package com.safecircle.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.safecircle.coach.CoachScheduler
import com.safecircle.data.CircleRepository
import com.safecircle.security.GuardianService

/**
 * Re-arms the guardian and the coach's nudge after a reboot or an app update.
 *
 * A protection app that goes quiet after a restart is worse than no protection, so this
 * runs on both BOOT_COMPLETED and MY_PACKAGE_REPLACED. Everything it does is local.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val c = context.applicationContext
                val repo = CircleRepository(c)
                if (repo.circles.activeCircleId() == null) return
                if (!repo.settings.getBoolean(SettingsKeys.GUARDIAN_RUNNING, true)) return
                GuardianService.start(c)
                if (repo.settings.getBoolean(SettingsKeys.COACH_NUDGES, true)) {
                    CoachScheduler.scheduleFromPattern(c)
                }
            }
        }
    }
}
