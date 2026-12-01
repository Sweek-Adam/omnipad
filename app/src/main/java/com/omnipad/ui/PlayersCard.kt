package com.omnipad.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import com.omnipad.ui.theme.StatusColors
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import com.omnipad.PROFILE_LABELS
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.omnipad.R
import org.json.JSONArray

/** One player as shown in the "Players" card. */
/** One player: its sources, the sideways halves, and the family of each full controller ("playstation"…). */
data class PlayerRow(
    val slot: Int,
    val sources: List<String>,
    val sideways: Set<String>,
    val families: Map<String, String> = emptyMap(),
    /** Bluetooth address of each Joy-Con 1 source (to spot third-party copies). */
    val addresses: Map<String, String> = emptyMap(),
    /** Sources whose motion sensors send data (empty for controllers without a gyroscope, such as Xbox ones). */
    val motion: Set<String> = emptySet(),
    /** Calibration type of each source (per model, or per device for "other" controllers). */
    val types: Map<String, String> = emptyMap(),
    /** Name each full controller gives itself ("DualSense Wireless Controller"). */
    val names: Map<String, String> = emptyMap(),
    /** Sources whose stick drifts (off-centre while left alone, see shell.DriftDetector). */
    val drift: Set<String> = emptySet(),
    /** Emulated type (shell.Profile id) of this player's virtual pad, -1 when unknown (older shell). */
    val emulated: Int = -1,
) {
    /** Sources that look like third-party Joy-Con (see isLikelyJoyConClone). */
    fun clones(context: Context): Set<String> =
        addresses.filter { (_, a) -> JoyConClones.isClone(context, a) }.keys
    /** Family colour of the player's card / test block. */
    val color: Color get() =
        if (sources.isNotEmpty() && sources.all { it.startsWith("L:") || it.startsWith("R:") }) FamilyColors.forJoyCons(sources)
        else FamilyColors.forFamily(sources.firstNotNullOfOrNull { families[it] })
}

fun parsePlayers(json: String): List<PlayerRow> = runCatching {
    val arr = JSONArray(json)
    (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        fun list(name: String) = o.getJSONArray(name).let { a -> (0 until a.length()).map { a.getString(it) } }
        val fam = o.optJSONObject("families")
        val families = fam?.keys()?.asSequence()?.associateWith { fam.getString(it) }.orEmpty()
        val adr = o.optJSONObject("addresses")
        val addresses = adr?.keys()?.asSequence()?.associateWith { adr.getString(it) }.orEmpty()
        val motion = o.optJSONArray("motion")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.orEmpty()
        fun map(name: String) = o.optJSONObject(name)?.let { m -> m.keys().asSequence().associateWith { m.getString(it) } }.orEmpty()
        val drift = o.optJSONArray("drift")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.orEmpty()
        PlayerRow(
            o.getInt("slot"), list("sources"), list("sideways").toSet(), families, addresses, motion, map("types"), map("names"), drift,
            o.optInt("emulated", -1),
        )
    }
}.getOrDefault(emptyList())

/** "L:jc2" → "Left Joy-Con 2", "F:pad:…" → "Controller" (translated). */
/**
 * Two players that can be paired again: each holds a single Joy-Con half (upright or sideways),
 * one left and one right. Returns their slots (left half's slot first), or null.
 */
fun pairCandidates(players: List<PlayerRow>): Pair<Int, Int>? {
    fun lone(prefix: String) = players.firstOrNull { p -> p.sources.size == 1 && p.sources[0].startsWith(prefix) }
    val l = lone("L:") ?: return null
    val r = lone("R:") ?: return null
    return l.slot to r.slot
}

fun sourceLabel(context: Context, key: String, family: String? = null, clone: Boolean = false): String = context.getString(
    when {
        clone && key.startsWith("L:") -> R.string.players_source_jc1c_left
        clone && key.startsWith("R:") -> R.string.players_source_jc1c_right
        key.startsWith("L:jc2") -> R.string.players_source_jc2_left
        key.startsWith("R:jc2") -> R.string.players_source_jc2_right
        key.startsWith("L:jc1") -> R.string.players_source_jc1_left
        key.startsWith("R:jc1") -> R.string.players_source_jc1_right
        family == "playstation" -> R.string.players_source_playstation
        family == "xbox" -> R.string.players_source_xbox
        family == "stadia" -> R.string.players_source_stadia
        family == "nintendo" -> R.string.players_source_switch_pro
        else -> R.string.players_source_pad
    },
)

/** Battery text of a player's sources: "94 %", or "Left 94 % · Right 91 %" for a pair. */
fun batteryText(context: Context, p: PlayerRow, batteries: Map<String, Int>): String? {
    val halves = p.sources.count { it.startsWith("L:") || it.startsWith("R:") }
    val parts = p.sources.mapNotNull { k ->
        val level = batteries[k] ?: return@mapNotNull null
        when {
            halves == 2 && k.startsWith("L:") -> context.getString(R.string.players_battery_left, level)
            halves == 2 && k.startsWith("R:") -> context.getString(R.string.players_battery_right, level)
            else -> context.getString(R.string.players_battery, level)
        }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

/** "about 3 h", "about 40 min". */
fun remainingText(context: Context, r: com.omnipad.RoughTime): String =
    context.getString(if (r.hours) R.string.battery_remaining_hours else R.string.battery_remaining_minutes, r.value)

/** Shortest time left among a player's sources, when one is known. */
fun playerRemaining(p: PlayerRow, estimates: Map<String, com.omnipad.RoughTime>): com.omnipad.RoughTime? =
    p.sources.mapNotNull { estimates[it] }.minByOrNull { if (it.hours) it.value * 60 else it.value }

/** Name of a player's controller(s): "Joy-Con 2 · pair", or the source names joined. */
fun playerTitle(context: Context, p: PlayerRow, clones: Set<String>): String {
    val kind = controllerKind(p.sources, p.families, clones)
    if (kind.shape == IconShape.PAIR && p.sources.size == 2) {
        return context.getString(
            when {
                kind.compatible -> R.string.players_pair_compatible
                kind.gen2 -> R.string.players_pair_jc2
                else -> R.string.players_pair_jc1
            },
        )
    }
    return p.sources.joinToString(" + ") {
        sourceLabel(context, it, p.families[it], it in clones) +
            if (it in p.sideways) " " + context.getString(R.string.players_sideways_suffix) else ""
    }
}

/**
 * Player cards with the actions the user needs. [onAction] receives ("split" | "pair" | "move" | "sideways" |
 * "upright", a, b); "move" swaps player a with a + b (long-press a card and drop it onto another). [onTest] opens
 * the test screen.
 */
@Composable
fun PlayersContent(
    players: List<PlayerRow>,
    batteries: Map<String, Int> = emptyMap(),
    onTest: () -> Unit,
    onCalibrateSticks: () -> Unit = {},
    /** Per-player types: the saved overrides, the global type, and the choice of one (null = like the others). */
    playerTypes: Map<Int, Int> = emptyMap(),
    globalType: Int = 0,
    onType: ((Int, Int?) -> Unit)? = null,
    onAction: (String, Int, Int) -> Unit,
) {
    val context = LocalContext.current
    val active = players.filter { it.sources.isNotEmpty() }
    // Two sideways halves of opposite sides can be paired again.
    val pair = pairCandidates(active)
    // Drag and drop: long-press a card, drag it onto another one, the two players swap numbers.
    val haptics = LocalHapticFeedback.current
    var dragged by remember { mutableStateOf<Int?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val bounds = remember { HashMap<Int, ClosedFloatingPointRange<Float>>() }
    // A dropped card shows its new place at once; the real list replaces it as soon as OmniPad answers.
    var pendingSwap by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(players) { pendingSwap = null }
    val shown = pendingSwap?.let { (x, y) ->
        players.map { p -> when (p.slot) { x -> p.copy(slot = y); y -> p.copy(slot = x); else -> p } }.sortedBy { it.slot }
    } ?: players
    fun dropTarget(): Int? {
        val from = dragged ?: return null
        val r = bounds[from] ?: return null
        val centre = (r.start + r.endInclusive) / 2 + dragY
        return bounds.entries.firstOrNull { it.key != from && centre in it.value }?.key
    }
    val target = dropTarget()
    val accent = MaterialTheme.colorScheme.primary
    // All cards are siblings in this column: their positions in it are the drop targets.
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (p in shown) {
            if (p.sources.isEmpty()) continue
            val clones = p.clones(context)
            val kind = controllerKind(p.sources, p.families, clones)
            val type = controllerType(p.sources, p.families, clones)
            val isDragged = dragged == p.slot
            val cardShape = MaterialTheme.shapes.medium
            Column(
                Modifier
                    .onGloballyPositioned { c ->
                        val top = c.positionInParent().y
                        if (!isDragged) bounds[p.slot] = top..(top + c.size.height)
                    }
                    .zIndex(if (isDragged) 1f else 0f)
                    .graphicsLayer {
                        translationY = if (isDragged) dragY else 0f
                        if (isDragged) { scaleX = 1.03f; scaleY = 1.03f; shadowElevation = 16f; shape = cardShape; clip = true }
                    }
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .then(if (target == p.slot) Modifier.border(2.dp, accent, cardShape) else Modifier)
                    .pointerInput(p.slot, players.size) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                dragged = p.slot
                                dragY = 0f
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onDrag = { change, amount -> change.consume(); dragY += amount.y },
                            onDragEnd = {
                                dropTarget()?.let { to ->
                                    pendingSwap = p.slot to to
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onAction("move", p.slot, to - p.slot)
                                }
                                dragged = null
                                dragY = 0f
                            },
                            onDragCancel = { dragged = null; dragY = 0f },
                        )
                    }
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
                        Text(p.slot.toString(), color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.ExtraBold)
                    }
                    ControllerIcon(kind, size = 36.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(playerTitle(context, p, clones), style = MaterialTheme.typography.titleSmall)
                        TypeLine(type, gen2 = kind.gen2)
                    }
                    if (active.size > 1) LineIconView(LineIcon.DRAG, MaterialTheme.colorScheme.outline)
                }
                val levels = p.sources.mapNotNull { k -> batteries[k]?.let { k to it } }
                val estimates = com.omnipad.BridgeForegroundService.batteryEstimates.collectAsState().value
                if (levels.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for ((k, level) in levels) {
                            BatteryTile(
                                when {
                                    levels.size == 1 -> stringResource(R.string.players_battery_title)
                                    k.startsWith("L:") -> stringResource(R.string.players_side_left)
                                    k.startsWith("R:") -> stringResource(R.string.players_side_right)
                                    else -> sourceLabel(context, k, p.families[k], k in clones)
                                },
                                level, estimates[k]?.let { remainingText(context, it) }, Modifier.weight(1f),
                            )
                        }
                    }
                }
                if (p.drift.isNotEmpty()) DriftWarning(onCalibrateSticks)
                val halves = p.sources.filter { it.startsWith("L:") || it.startsWith("R:") }
                if (halves.size == 1 && halves[0] !in p.sideways && p.sources.size == 1) {
                    Hint(stringResource(R.string.players_single_hint))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (halves.size == 2) PillAction(stringResource(R.string.players_split)) { onAction("split", p.slot, 0) }
                    if (halves.size == 1 && halves[0] !in p.sideways) {
                        PillAction(stringResource(R.string.players_sideways)) { onAction("sideways", p.slot, 0) }
                    }
                    if (halves.size == 1 && halves[0] in p.sideways) {
                        PillAction(stringResource(R.string.players_upright)) { onAction("upright", p.slot, 0) }
                    }
                    if (pair != null && p.slot == pair.first) {
                        PillAction(stringResource(R.string.players_pair)) { onAction("pair", pair.first, pair.second) }
                    }
                    if (onType != null) TypeAction(p, playerTypes[p.slot], globalType) { onType(p.slot, it) }
                    PillAction(stringResource(R.string.main_test), tonal = true, onClick = onTest)
                }
            }
        }
    }
}

/** A stick of this player drifts: the warning and a shortcut to the stick calibration. */
@Composable
fun DriftWarning(onCalibrate: () -> Unit) {
    Text(
        stringResource(R.string.drift_warning), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
    )
    FilledTonalButton(onClick = onCalibrate, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(stringResource(R.string.drift_calibrate))
    }
}

/** "Type: PS5" with its menu: like the other players (the global type), or one of the three types. */
@Composable
private fun TypeAction(p: PlayerRow, override: Int?, globalType: Int, onChoose: (Int?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val shown = p.emulated.takeIf { it in PROFILE_LABELS.indices } ?: override ?: globalType
    Box {
        PillAction(stringResource(R.string.players_type, PROFILE_LABELS.getOrElse(shown) { PROFILE_LABELS[0] })) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.players_type_follow, PROFILE_LABELS.getOrElse(globalType) { PROFILE_LABELS[0] })) },
                leadingIcon = { RadioButton(selected = override == null, onClick = null) },
                onClick = { open = false; onChoose(null) },
            )
            PROFILE_LABELS.forEachIndexed { id, label ->
                DropdownMenuItem(
                    text = { Text(label) },
                    leadingIcon = { RadioButton(selected = override == id, onClick = null) },
                    onClick = { open = false; onChoose(id) },
                )
            }
        }
    }
}

@Composable
private fun PillAction(label: String, tonal: Boolean = false, onClick: () -> Unit) {
    if (tonal) FilledTonalButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) { Text(label) }
    else OutlinedButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) { Text(label) }
}

/** Battery of one source: label, bar, percentage. */
@Composable
private fun BatteryTile(label: String, level: Int, remaining: String?, modifier: Modifier = Modifier) {
    val c = when {
        level <= 15 -> StatusColors.Error
        level <= 35 -> StatusColors.Warning
        else -> StatusColors.Ready
    }
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            Box(Modifier.fillMaxWidth(level.coerceIn(0, 100) / 100f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c))
        }
        Text(stringResource(R.string.players_battery, level), style = MaterialTheme.typography.titleSmall)
        if (remaining != null) {
            Text(remaining, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
