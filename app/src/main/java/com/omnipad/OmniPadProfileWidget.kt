package com.omnipad

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * Home screen widget with the three emulated types (Xbox, PS5, Switch Pro), the saved one highlighted. A tap saves
 * the type as the default and, while OmniPad runs, recreates the virtual pads with it (same path as the
 * notification's Type action); while stopped it is only saved.
 */
class OmniPadProfileWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) manager.updateAppWidget(id, views(context))
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_SET_TYPE) {
            val type = intent.getIntExtra(EXTRA_TYPE, -1)
            if (type in PROFILE_LABELS.indices) BridgeForegroundService.setDefaultType(context, type)
            return
        }
        super.onReceive(context, intent)
    }

    companion object {
        private const val ACTION_SET_TYPE = "com.omnipad.SET_TYPE"
        private const val EXTRA_TYPE = "type"
        private val PILLS = intArrayOf(R.id.widget_type_0, R.id.widget_type_1, R.id.widget_type_2)

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, OmniPadProfileWidget::class.java))
            if (ids.isEmpty()) return
            val v = views(context)
            for (id in ids) manager.updateAppWidget(id, v)
        }

        private fun views(context: Context): RemoteViews {
            val saved = context.getSharedPreferences("settings", Context.MODE_PRIVATE).getInt("profile", 0)
            return RemoteViews(context.packageName, R.layout.widget_profile).apply {
                PILLS.forEachIndexed { type, id ->
                    val on = type == saved
                    setTextViewText(id, PROFILE_LABELS[type])
                    setInt(id, "setBackgroundResource", if (on) R.drawable.widget_pill_accent else R.drawable.widget_pill_neutral)
                    setColorStateList(id, "setTextColor", if (on) android.R.color.system_neutral1_900 else android.R.color.system_neutral1_50)
                    val click = Intent(context, OmniPadProfileWidget::class.java).setAction(ACTION_SET_TYPE).putExtra(EXTRA_TYPE, type)
                    setOnClickPendingIntent(
                        id,
                        PendingIntent.getBroadcast(context, 40 + type, click, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
                    )
                }
            }
        }
    }
}
