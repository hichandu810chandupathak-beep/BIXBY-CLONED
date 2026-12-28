package com.sam.assistant

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** A home screen button that opens one of Sam's screens. */
abstract class SamButtonWidget(private val layout: Int, private val target: Class<*>) : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val open = PendingIntent.getActivity(context, layout,
            Intent(context, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val views = RemoteViews(context.packageName, layout).apply { setOnClickPendingIntent(R.id.widgetRoot, open) }
        manager.updateAppWidget(ids, views)
    }
}

class TalkWidget : SamButtonWidget(R.layout.widget_talk, AssistActivity::class.java)

class PaymentWidget : SamButtonWidget(R.layout.widget_payment, PaymentActivity::class.java)
