package com.safecircle.coach

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.safecircle.core.Dates
import com.safecircle.core.GuardianNotifier
import com.safecircle.data.CircleRepository

/**
 * CoachScheduler — arms the pre-urge nudge.
 *
 * Uses AlarmManager.setInexactRepeatingStyle via one-shot re-arms each day so the nudge can
 * move as the user's pattern moves. `setAndAllowWhileIdle` keeps it working in Doze without
 * needing an exact-alarm permission (which we deliberately do not request: exact alarms are
 * a privacy/annoyance cost we don't need for a gentle nudge).
 *
 * If the OS delays the alarm, the receiver recomputes from the LIVE urge log each time, so
 * the nudge is always about the *current* pattern, never a stale one.
 */
object CoachScheduler {

    private const val REQ = 7101
    const val ACTION_NUDGE = "com.safecircle.coach.NUDGE"

    /** (Re)arm for tomorrow's nudge at the learned minute, or 21:00 as a gentle default. */
    fun scheduleFromPattern(context: Context) {
        val repo = CircleRepository(context)
        val minute = CoachModel.analyse(repo.urges.recent(500)).nudgeMinuteOfDay ?: (21 * 60)
        scheduleAt(context, minute)
    }

    fun scheduleAt(context: Context, minuteOfDay: Int) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        pending(context).let { am.cancel(it) }
        val zone = java.time.ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val todayStart = Dates.startOfDay(now, zone)
        var fireAt = todayStart + minuteOfDay * 60_000L
        if (fireAt <= now + 60_000L) fireAt += 24 * 60 * 60 * 1000L
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fireAt, pending(context)) }
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(pending(context))
    }

    private fun pending(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQ,
        Intent(context, CoachNudgeReceiver::class.java).setAction(ACTION_NUDGE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** True when the user has turned the coach's reminders off in settings. */
    fun remindersAllowed(context: Context): Boolean =
        CircleRepository(context).settings.getBoolean(com.safecircle.core.SettingsKeys.COACH_NUDGES, true)
}

/**
 * Fires the pre-urge nudge. Builds it on a background dispatcher, then re-arms for tomorrow.
 * All work is local; the receiver never touches the network.
 */
class CoachNudgeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (!CoachScheduler.remindersAllowed(context)) return
        val appContext = context.applicationContext
        val pending = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            try {
                val repo = CircleRepository(appContext)
                val engine = CoachEngine(repo.urges, repo.plan)
                val language = com.safecircle.core.AppLanguage.fromCode(repo.settings.get(com.safecircle.core.SettingsKeys.LANGUAGE))
                val nudge = engine.preUrgeNudge(language)
                GuardianNotifier.showCoachNudge(appContext, nudge.title.text(language), nudge.body)
                // Re-arm for the next day, using the freshest pattern.
                CoachScheduler.scheduleFromPattern(appContext)
            } catch (t: Throwable) {
                // A missed nudge is better than a crash; the guardian will re-arm later.
            } finally {
                pending.finish()
            }
        }
    }
}
