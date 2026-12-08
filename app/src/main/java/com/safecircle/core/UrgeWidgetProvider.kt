package com.safecircle.core

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.safecircle.R
import com.safecircle.ui.UrgeMomentActivity

/**
 * Home-screen widget: one enormous target that opens the urge moment.
 * No configuration, no data read, no update schedule.
 */
class UrgeWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_urge)
        val intent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, UrgeMomentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        views.setOnClickPendingIntent(R.id.widgetRoot, intent)
        for (id in appWidgetIds) manager.updateAppWidget(id, views)
    }
}
