package com.omnipad

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.SizeF
import android.widget.RemoteViews
import com.omnipad.ui.parsePlayers

/**
 * Home screen widget: OmniPad's state and a Start / Stop button; from 4 cells wide, the players with their battery.
 * Redrawn by [BridgeForegroundService] when its state changes (see [Widgets]).
 */
class OmniPadWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) manager.updateAppWidget(id, views(context))
    }

    companion object {
        /** Redraws every OmniPad widget on the home screens. */
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, OmniPadWidget::class.java))
            if (ids.isEmpty()) return
            val v = views(context)
            for (id in ids) manager.updateAppWidget(id, v)
        }

        /** "P1 94 % · P2 72 %", or the "no controller" text. */
        fun summary(context: Context): String {
            val players = parsePlayers(BridgeForegroundService.players.value)
            val parts = playerSummaries(players, BridgeForegroundService.batteries.value) { p, level ->
                if (level == null) context.getString(R.string.widget_player, p.slot)
                else context.getString(R.string.widget_player_battery, p.slot, level)
            }
            return parts.joinToString(" · ").ifEmpty { context.getString(R.string.widget_no_controller) }
        }

        private fun views(context: Context): RemoteViews {
            val running = BridgeForegroundService.running.value
            val summary = if (running) summary(context) else ""
            fun build(layout: Int) = RemoteViews(context.packageName, layout).apply {
                setTextViewText(R.id.widget_state, context.getString(if (running) R.string.tile_active else R.string.tile_stopped))
                setColorStateList(
                    R.id.widget_state, "setTextColor",
                    if (running) android.R.color.system_accent1_200 else android.R.color.system_neutral2_200,
                )
                setTextViewText(R.id.widget_button, context.getString(if (running) R.string.notif_stop else R.string.widget_start))
                setInt(R.id.widget_button, "setBackgroundResource", if (running) R.drawable.widget_pill_neutral else R.drawable.widget_pill_accent)
                setColorStateList(
                    R.id.widget_button, "setTextColor",
                    if (running) android.R.color.system_neutral1_50 else android.R.color.system_neutral1_900,
                )
                setOnClickPendingIntent(
                    R.id.widget_button,
                    if (running) BridgeForegroundService.stopPendingIntent(context) else BridgeForegroundService.widgetStartPendingIntent(context),
                )
                setOnClickPendingIntent(R.id.widget_root, Widgets.openApp(context))
                if (layout == R.layout.widget_main_wide) {
                    setTextViewText(R.id.widget_summary, summary)
                    setViewVisibility(R.id.widget_summary, if (summary.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE)
                }
            }
            return RemoteViews(
                mapOf(
                    SizeF(110f, 40f) to build(R.layout.widget_main_small),
                    SizeF(250f, 40f) to build(R.layout.widget_main_wide),
                ),
            )
        }
    }
}

/** Shared helpers of the home screen widgets. */
object Widgets {
    /** Opens OmniPad (tap on a widget's background). */
    fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 30, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Redraws the widgets that show OmniPad's state or the saved type (start, stop, controller or type change). */
    fun refreshStatus(context: Context) {
        runCatching { OmniPadWidget.updateAll(context) }
        runCatching { OmniPadProfileWidget.updateAll(context) }
    }

    /** Redraws the "My games" widget (per-app rules changed). */
    fun refreshGames(context: Context) {
        runCatching { OmniPadGamesWidget.updateAll(context.applicationContext) }
    }
}
