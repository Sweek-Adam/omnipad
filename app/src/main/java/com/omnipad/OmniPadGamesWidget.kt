package com.omnipad

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.drawable.toBitmap

/**
 * "My games" widget: the apps that have a per-app rule (up to 8). A tap goes through [GameLaunchActivity], which
 * starts OmniPad when needed and opens the game; the per-app profile poll then applies its rule. Without rules, a
 * text opens the Per-app profiles page.
 */
class OmniPadGamesWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        if (ids.isEmpty()) return
        val v = views(context)
        for (id in ids) manager.updateAppWidget(id, v)
    }

    companion object {
        private val SLOTS = intArrayOf(
            R.id.game_slot_0, R.id.game_slot_1, R.id.game_slot_2, R.id.game_slot_3,
            R.id.game_slot_4, R.id.game_slot_5, R.id.game_slot_6, R.id.game_slot_7,
        )
        private val ICONS = intArrayOf(
            R.id.game_icon_0, R.id.game_icon_1, R.id.game_icon_2, R.id.game_icon_3,
            R.id.game_icon_4, R.id.game_icon_5, R.id.game_icon_6, R.id.game_icon_7,
        )
        private val LABELS = intArrayOf(
            R.id.game_label_0, R.id.game_label_1, R.id.game_label_2, R.id.game_label_3,
            R.id.game_label_4, R.id.game_label_5, R.id.game_label_6, R.id.game_label_7,
        )

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, OmniPadGamesWidget::class.java))
            if (ids.isEmpty()) return
            val v = views(context)
            for (id in ids) manager.updateAppWidget(id, v)
        }

        private class Game(val pkg: String, val label: String, val icon: Bitmap)

        private fun games(context: Context): List<Game> {
            val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            val pm = context.packageManager
            val rules = decodeAppRules(prefs.getString(APP_RULES_KEY, "") ?: "")
            // Small bitmaps: every widget update travels through a binder transaction.
            val size = (40 * context.resources.displayMetrics.density).toInt().coerceAtMost(112)
            return widgetGames(rules, { pkg -> runCatching { pm.getApplicationInfo(pkg, 0) }.isSuccess }).mapNotNull { pkg ->
                runCatching {
                    val info = pm.getApplicationInfo(pkg, 0)
                    Game(pkg, pm.getApplicationLabel(info).toString(), pm.getApplicationIcon(info).toBitmap(size, size))
                }.getOrNull()
            }
        }

        private fun views(context: Context): RemoteViews {
            val games = games(context)
            fun build(layout: Int, labels: Boolean) = RemoteViews(context.packageName, layout).apply {
                setViewVisibility(R.id.widget_games_empty, if (games.isEmpty()) View.VISIBLE else View.GONE)
                setOnClickPendingIntent(R.id.widget_games_empty, openAppProfiles(context))
                setViewVisibility(R.id.game_row_0, if (games.isEmpty()) View.GONE else View.VISIBLE)
                if (labels) setViewVisibility(R.id.game_row_1, if (games.size > 4) View.VISIBLE else View.GONE)
                SLOTS.forEachIndexed { i, slot ->
                    val g = games.getOrNull(i)
                    // A grid row keeps its empty slots (invisible) so the icons stay aligned in columns.
                    setViewVisibility(slot, if (g != null) View.VISIBLE else if (labels) View.INVISIBLE else View.GONE)
                    if (g == null) return@forEachIndexed
                    setImageViewBitmap(ICONS[i], g.icon)
                    setContentDescription(ICONS[i], g.label)
                    if (labels) setTextViewText(LABELS[i], g.label)
                    setOnClickPendingIntent(slot, GameLaunchActivity.pendingIntent(context, g.pkg, i))
                }
            }
            return RemoteViews(
                mapOf(
                    SizeF(180f, 40f) to build(R.layout.widget_games_row, labels = false),
                    SizeF(180f, 130f) to build(R.layout.widget_games_grid, labels = true),
                ),
            )
        }

        private fun openAppProfiles(context: Context): PendingIntent = PendingIntent.getActivity(
            context, 31,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MainActivity.EXTRA_OPEN_APP_PROFILES, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}

/**
 * Invisible trampoline of the "My games" widget. It is an activity on purpose: a widget tap launches it in the
 * foreground, so it may both start the foreground service and open the game (Android 12+ forbids starting an
 * activity from a broadcast receiver in the background, and limits foreground service starts).
 */
class GameLaunchActivity : android.app.Activity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent.getStringExtra(EXTRA_PACKAGE)
        if (!BridgeForegroundService.running.value) {
            val shizukuReady = runCatching {
                rikka.shizuku.Shizuku.pingBinder() &&
                    rikka.shizuku.Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
            val bt = listOf(android.Manifest.permission.BLUETOOTH_SCAN, android.Manifest.permission.BLUETOOTH_CONNECT)
                .all { checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED }
            when (tileAction(false, shizukuReady, bt)) {
                TileAction.START -> runCatching {
                    val origin = StartOrigin.parse(intent.getStringExtra(EXTRA_ORIGIN) ?: StartOrigin.WIDGET.id)
                    BridgeForegroundService.start(this, ConfigStore.load(this), origin)
                }
                // Same as the tile: without Shizuku or the Bluetooth permissions, OmniPad opens instead (no game).
                TileAction.OPEN_GUIDE, TileAction.OPEN_APP -> {
                    startActivity(
                        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            .putExtra(MainActivity.EXTRA_OPEN_GUIDE, !shizukuReady),
                    )
                    finish()
                    return
                }
                TileAction.STOP -> {}
            }
        }
        if (pkg != null) {
            packageManager.getLaunchIntentForPackage(pkg)?.let { launch ->
                runCatching { startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
        finish()
    }

    companion object {
        private const val EXTRA_PACKAGE = "package"
        private const val EXTRA_ORIGIN = "origin"

        /** Opens game [pkg] from OmniPad's own "My games" screen (in the foreground), starting OmniPad when needed. */
        fun intent(context: Context, pkg: String): Intent =
            Intent(context, GameLaunchActivity::class.java).putExtra(EXTRA_PACKAGE, pkg)
                .putExtra(EXTRA_ORIGIN, StartOrigin.LIBRARY.id).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)

        /** Opens game [pkg] (null: only starts OmniPad, widget Start button); [slot] keeps the intents apart. */
        fun pendingIntent(context: Context, pkg: String?, slot: Int): PendingIntent = PendingIntent.getActivity(
            context, 50 + slot,
            Intent(context, GameLaunchActivity::class.java).setData(Uri.fromParts("package", pkg ?: "-", null))
                .putExtra(EXTRA_PACKAGE, pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
