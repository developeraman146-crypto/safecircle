package com.safecircle

import android.app.Application
import com.safecircle.coach.CoachScheduler
import com.safecircle.core.AppLanguage
import com.safecircle.core.CoachSchedulerBridge
import com.safecircle.core.GuardianNotifier
import com.safecircle.core.SettingsKeys
import com.safecircle.data.CircleRepository
import com.safecircle.security.GuardianService

/**
 * Application entry point. Deliberately does almost nothing: no crash reporter, no
 * analytics SDK, no network client, no warm-up that would phone home. It only starts the
 * local guardian and wires the pure-domain layer to the Android scheduler.
 */
class SafeCircleApp : Application() {

    override fun onCreate() {
        super.onCreate()

        // Let the pure domain layer request a nudge re-arm without importing AlarmManager.
        CoachSchedulerBridge.rescheduler = { repo -> CoachScheduler.scheduleFromPattern(this) }

        GuardianNotifier.ensureChannels(this)

        val repo = CircleRepository(this)
        val language = AppLanguage.fromCode(repo.settings.get(SettingsKeys.LANGUAGE))
        com.safecircle.core.applyAppLanguage(this, language)

        // Start protection only once a circle exists; before that the onboarding flow owns the screen.
        if (repo.circles.activeCircleId() != null && repo.settings.getBoolean(SettingsKeys.GUARDIAN_RUNNING, true)) {
            GuardianService.start(this)
        }
    }
}
