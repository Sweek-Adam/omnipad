package com.omnipad

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Public automation actions (Tasker, Modes and routines, adb), sent to [AutomationReceiver]. */
const val ACTION_START = "com.omnipad.action.START"
const val ACTION_STOP = "com.omnipad.action.STOP"
/** Extra "type": xbox, ps5 (or playstation), switch, or the id 0..2. */
const val ACTION_SET_TYPE = "com.omnipad.action.SET_TYPE"
/** Extra "profile": a remap profile name (any case), its position (0 = default), or "default". */
const val ACTION_SET_PROFILE = "com.omnipad.action.SET_PROFILE"
const val EXTRA_AUTOMATION_TYPE = "type"
const val EXTRA_AUTOMATION_PROFILE = "profile"

/** What an automation intent asks. */
sealed interface AutomationCommand {
    data object Start : AutomationCommand
    data object Stop : AutomationCommand
    /** Emulated type, shell.Profile id. */
    data class SetType(val type: Int) : AutomationCommand
    /** Remap profile, by its stored name. */
    data class SetProfile(val name: String) : AutomationCommand
}

private val TYPE_NAMES = mapOf(
    "xbox" to 0, "ps5" to 1, "playstation" to 1, "dualsense" to 1, "switch" to 2, "pro" to 2, "switchpro" to 2,
)

/**
 * The command of an intent with [action] and its extras [type] / [profile], given the saved remap profile
 * [names] (default first). Null when the action is unknown or its extra is missing or matches nothing.
 */
fun automationCommand(action: String?, type: String?, profile: String?, names: List<String>): AutomationCommand? = when (action) {
    ACTION_START -> AutomationCommand.Start
    ACTION_STOP -> AutomationCommand.Stop
    ACTION_SET_TYPE -> type?.trim()?.lowercase()?.let { t ->
        (TYPE_NAMES[t.replace(" ", "")] ?: t.toIntOrNull()?.takeIf { it in PROFILE_LABELS.indices })?.let { AutomationCommand.SetType(it) }
    }
    ACTION_SET_PROFILE -> profile?.trim()?.let { p ->
        val name = when {
            p.equals("default", ignoreCase = true) -> DEFAULT_PROFILE
            else -> names.firstOrNull { it == p } ?: names.firstOrNull { it.equals(p, ignoreCase = true) }
                ?: p.toIntOrNull()?.let { names.getOrNull(it) }
        }
        name?.let { AutomationCommand.SetProfile(it) }
    }
    else -> null
}

/** Shell command sending [action] (with string [extras]) to OmniPad's receiver in package [pkg], to copy. */
fun automationShellCommand(pkg: String, action: String, vararg extras: Pair<String, String>): String = buildString {
    append("am broadcast -a ").append(action).append(" -n ").append(pkg).append("/.AutomationReceiver")
    for ((k, v) in extras) append(" --es ").append(k).append(' ').append(shellQuote(v))
}

private fun shellQuote(v: String): String =
    if (v.isNotEmpty() && v.all { it.isLetterOrDigit() || it in "._-" }) v else "'" + v.replace("'", "'\\''") + "'"

/**
 * Receives the automation actions. START follows the automatic start: Android may refuse a foreground service
 * started from the background, a notification then offers to start. STOP, SET_TYPE and SET_PROFILE use the same
 * paths as the notification and the widgets (while stopped, the type and the profile are only saved).
 */
class AutomationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val names = RemapStore.profiles(context).map { it.name }
        val cmd = automationCommand(
            intent.action, intent.getStringExtra(EXTRA_AUTOMATION_TYPE), intent.getStringExtra(EXTRA_AUTOMATION_PROFILE), names,
        ) ?: return
        when (cmd) {
            AutomationCommand.Start -> {
                if (BridgeForegroundService.running.value) return
                val config = ConfigStore.load(context)
                try {
                    BridgeForegroundService.start(context, config, StartOrigin.AUTOMATION)
                } catch (e: Exception) {
                    AutoStartReceiver.notifyStart(
                        context, config, StartOrigin.AUTOMATION, null,
                        context.getString(R.string.notif_automation_title), context.getString(R.string.notif_automation_text),
                    )
                }
            }
            AutomationCommand.Stop -> if (BridgeForegroundService.running.value) BridgeForegroundService.stop(context)
            is AutomationCommand.SetType -> BridgeForegroundService.setDefaultType(context, cmd.type)
            is AutomationCommand.SetProfile -> BridgeForegroundService.setRemapProfile(context, cmd.name)
        }
    }
}
