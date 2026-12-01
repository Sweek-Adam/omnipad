package com.omnipad

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.omnipad.shell.MENU_BACK
import com.omnipad.shell.MENU_CONFIRM
import com.omnipad.shell.MENU_DOWN
import com.omnipad.shell.MENU_LEFT
import com.omnipad.shell.MENU_RIGHT
import com.omnipad.shell.MENU_UP

/** Active touch layouts ("package<TAB>layout" lines) without those of the apps paused from the quick menu. */
fun dropTouchLayouts(active: String, paused: Set<String>): String =
    if (paused.isEmpty()) active else active.lines().filter { it.isNotEmpty() && it.substringBefore('\t') !in paused }.joinToString("\n")

/** True when [pkg] has an active touch layout in [active]. */
fun hasTouchLayout(active: String, pkg: String?): Boolean =
    pkg != null && active.lines().any { it.substringBefore('\t') == pkg }

/** What the shell gets: the saved configuration, with the turbo off while it is paused from the quick menu. */
fun shellConfig(c: BridgeConfig, turboPaused: Boolean): BridgeConfig = if (turboPaused) c.copy(turboButtons = 0) else c

/** Global type and per-player types after the quick menu's Type row was used. */
data class TypeChange(val global: Int, val playerTypes: Map<Int, Int>)

/**
 * The quick menu's Type row for player [slot]: its own type turns when it has one ([types]), else the global type
 * (every player following it changes).
 */
fun quickMenuTypeChange(global: Int, types: Map<Int, Int>, slot: Int): TypeChange =
    types[slot]?.let { TypeChange(global, types + (slot to nextControllerType(it))) } ?: TypeChange(nextControllerType(global), types)

/** Row selected after moving [delta] from [index] among [count] rows (wraps around). */
fun menuMove(index: Int, delta: Int, count: Int): Int = ((index + delta) % count + count) % count

/** What the quick menu shows and changes; implemented by the service. */
interface QuickMenuHost {
    fun batteryLines(): List<String>
    /** Type of player [slot]'s pad, and the Type row used by that player (see [quickMenuTypeChange]). */
    fun typeLabel(slot: Int): String
    fun nextType(slot: Int)
    /** null: no touch layout for the app in front; else whether it is paused. */
    fun touchPaused(): Boolean?
    fun toggleTouch()
    /** null: no turbo button; else whether the turbo is paused. */
    fun turboPaused(): Boolean?
    fun toggleTurbo()
    fun nintendoLayout(): Boolean
    /** The menu opened (slot) or closed (0). */
    fun menuShown(slot: Int)
}

/**
 * Quick menu shown over the game (TYPE_APPLICATION_OVERLAY, never focusable: the game keeps its input focus). Driven
 * by the controller through [key] (the shell mutes that player's pad meanwhile), or by touch. Main thread.
 */
class QuickMenu(context: Context, private val host: QuickMenuHost) {
    private val ctx = context.applicationContext
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private var root: LinearLayout? = null
    private val rows = ArrayList<TextView>()
    private var selected = 0
    private var batteries: TextView? = null
    var slot = 0
        private set

    val shown get() = root != null

    /** Opens the menu for player [slot]; false when Android does not allow OmniPad to draw over other apps. */
    fun show(slot: Int): Boolean {
        if (root != null) { close(); }
        if (!android.provider.Settings.canDrawOverlays(ctx)) return false
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(16))
            background = GradientDrawable().apply { cornerRadius = dp(20).toFloat(); setColor(0xF01D2027.toInt()) }
            layoutDirection = ctx.resources.configuration.layoutDirection
        }
        fun text(size: Float, color: Int) = TextView(ctx).apply { textSize = size; setTextColor(color) }
        panel.addView(text(18f, 0xFFE3E2E9.toInt()).apply { text = ctx.getString(R.string.quick_menu_title, slot) })
        batteries = text(13f, 0xFFC5C6D0.toInt()).apply { setPadding(0, dp(6), 0, dp(10)) }
        panel.addView(batteries)
        rows.clear()
        repeat(4) { i ->
            val row = text(16f, 0xFFE3E2E9.toInt()).apply {
                setPadding(dp(14), dp(10), dp(14), dp(10))
                setOnClickListener { selected = i; activate(i) }
            }
            rows += row
            panel.addView(row, LinearLayout.LayoutParams(dp(320), LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        panel.addView(text(12f, 0xFF8F909A.toInt()).apply {
            text = ctx.getString(if (host.nintendoLayout()) R.string.quick_menu_hint_nintendo else R.string.quick_menu_hint)
            setPadding(0, dp(10), 0, 0)
        })
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.CENTER }
        if (runCatching { wm.addView(panel, params) }.isFailure) return false
        root = panel
        this.slot = slot
        selected = 0
        render()
        host.menuShown(slot)
        return true
    }

    fun key(k: Int) {
        if (root == null) return
        when (k) {
            MENU_UP -> selected = menuMove(selected, -1, rows.size)
            MENU_DOWN -> selected = menuMove(selected, 1, rows.size)
            MENU_LEFT, MENU_RIGHT -> if (selected == ROW_TYPE) host.nextType(slot)
            MENU_CONFIRM -> { activate(selected); return }
            MENU_BACK -> { close(); return }
        }
        render()
    }

    private fun activate(i: Int) {
        when (i) {
            ROW_TYPE -> host.nextType(slot)
            ROW_TOUCH -> host.toggleTouch()
            ROW_TURBO -> host.toggleTurbo()
            ROW_CLOSE -> { close(); return }
        }
        render()
    }

    /** Batteries and labels again (also after a change the service made). */
    fun render() {
        if (root == null) return
        batteries?.text = host.batteryLines().ifEmpty { listOf(ctx.getString(R.string.quick_menu_no_battery)) }.joinToString("\n")
        rows[ROW_TYPE].text = ctx.getString(R.string.quick_menu_type, host.typeLabel(slot))
        rows[ROW_TOUCH].text = ctx.getString(
            when (host.touchPaused()) { null -> R.string.quick_menu_touch_none; true -> R.string.quick_menu_touch_paused; false -> R.string.quick_menu_touch_on },
        )
        rows[ROW_TURBO].text = ctx.getString(
            when (host.turboPaused()) { null -> R.string.quick_menu_turbo_none; true -> R.string.quick_menu_turbo_paused; false -> R.string.quick_menu_turbo_on },
        )
        rows[ROW_CLOSE].text = ctx.getString(R.string.quick_menu_close)
        rows.forEachIndexed { i, r ->
            r.background = if (i == selected) GradientDrawable().apply { cornerRadius = 24f; setColor(0xFF2B4678.toInt()) } else null
            r.visibility = View.VISIBLE
        }
    }

    fun close() {
        val r = root ?: return
        root = null
        runCatching { wm.removeView(r) }
        slot = 0
        host.menuShown(0)
    }

    private companion object {
        const val ROW_TYPE = 0
        const val ROW_TOUCH = 1
        const val ROW_TURBO = 2
        const val ROW_CLOSE = 3
    }
}
