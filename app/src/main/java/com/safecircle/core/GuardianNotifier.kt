package com.safecircle.core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.safecircle.R

/**
 * All notifications in one place, so the notification surface is auditable at a glance.
 *
 * Design rules for a 2am user: no noise, no badges that count failures, no red "you
 * failed" language. Notifications either offer a one-tap helpful action or tell the buddy
 * something they need to know.
 */
object GuardianNotifier {

    const val CHANNEL_GUARD = "guardian"
    const val CHANNEL_NUDGE = "nudge"
    const val CHANNEL_BUDDY = "buddy"

    private const val ID_GUARD = 1001
    private const val ID_PROTECTION_REMOVED = 1002
    private const val ID_NUDGE = 2001

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_GUARD, context.getString(R.string.channel_guardian), NotificationManager.IMPORTANCE_LOW).apply {
                description = context.getString(R.string.channel_guardian_desc)
                setShowBadge(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_NUDGE, context.getString(R.string.channel_nudge), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.channel_nudge_desc)
                setShowBadge(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_BUDDY, context.getString(R.string.channel_buddy), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.channel_buddy_desc)
                setShowBadge(true)
            },
        )
    }

    /** The persistent guardian notification: quiet, always says what is happening. */
    fun showGuardian(context: Context, title: String, text: String) {
        ensureChannels(context)
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, com.safecircle.ui.MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_GUARD)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(open)
            .build()
        notifySafely(context, ID_GUARD, n)
    }

    /** "Protection was removed" — shown to the user so it cannot pass silently. */
    fun notifyProtectionRemoved(context: Context) {
        ensureChannels(context)
        val open = PendingIntent.getActivity(
            context, 1,
            Intent(context, com.safecircle.ui.MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_GUARD)
            .setSmallIcon(R.drawable.ic_shield_off)
            .setContentTitle(context.getString(R.string.notif_protection_removed_title))
            .setContentText(context.getString(R.string.notif_protection_removed_text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.notif_protection_removed_text)))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        notifySafely(context, ID_PROTECTION_REMOVED, n)
    }

    /** Pre-urge nudge from the coach. Opens the urge-moment screen directly. */
    fun showCoachNudge(context: Context, title: String, text: String) {
        ensureChannels(context)
        val open = PendingIntent.getActivity(
            context, 2,
            Intent(context, com.safecircle.ui.UrgeMomentActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_NUDGE)
            .setSmallIcon(R.drawable.ic_heart)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        notifySafely(context, ID_NUDGE, n)
    }

    fun cancelGuardian(context: Context) {
        NotificationManagerCompat.from(context).cancel(ID_GUARD)
    }

    private fun notifySafely(context: Context, id: Int, n: android.app.Notification) {
        // POST_NOTIFICATIONS may be denied; never crash, the in-app state still shows everything.
        runCatching { NotificationManagerCompat.from(context).notify(id, n) }
    }
}
