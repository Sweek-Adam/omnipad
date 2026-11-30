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
import androidx.compose.material3.Text
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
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
        PlayerRow(o.getInt("slot"), list("sources"), list("sideways").toSet(), families, addresses)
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

/**
 * Players list with the actions the user needs, plus a reminder of the controller gestures.
 * [onAction] receives ("split" | "pair" | "move" | "sideways" | "upright", a, b); "move" swaps player a with a + b
 * (drag and drop of a card onto another).
 */
@Composable
fun PlayersContent(
    players: List<PlayerRow>,
    running: Boolean,
    batteries: Map<String, Int> = emptyMap(),
    onAction: (String, Int, Int) -> Unit,
) {
    val context = LocalContext.current
    val active = players.filter { it.sources.isNotEmpty() }
    if (!running) {
        Text(stringResource(R.string.players_start_hint), style = MaterialTheme.typography.bodySmall)
    } else if (active.isEmpty()) {
        Text(stringResource(R.string.players_none_connected), style = MaterialTheme.typography.bodySmall)
    }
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
    if (active.size > 1) {
        Text(stringResource(R.string.players_drag_hint), style = MaterialTheme.typography.bodySmall)
    }
    for (p in shown) {
        if (p.sources.isEmpty()) continue
        val color = p.color
        val clones = p.clones(context)
        val isDragged = dragged == p.slot
        TintedBlock(
            color = color,
            striped = clones.isNotEmpty(),
            modifier = Modifier
                .onGloballyPositioned { c ->
                    val top = c.positionInParent().y
                    if (!isDragged) bounds[p.slot] = top..(top + c.size.height)
                }
                .zIndex(if (isDragged) 1f else 0f)
                .graphicsLayer {
                    translationY = if (isDragged) dragY else 0f
                    if (isDragged) { scaleX = 1.03f; scaleY = 1.03f; shadowElevation = 12f }
                }
                .then(if (target == p.slot) Modifier.border(2.dp, color, RoundedCornerShape(12.dp)) else Modifier)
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
                                onAction("move", p.slot, to - p.slot)
                            }
                            dragged = null
                            dragY = 0f
                        },
                        onDragCancel = { dragged = null; dragY = 0f },
                    )
                },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.players_slot_badge, p.slot), color = Color.White, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    for (s in p.sources) {
                        val battery = batteries[s]?.let { "  ·  $it %" } ?: ""
                        Text(
                            sourceLabel(context, s, p.families[s], s in clones) + (if (s in p.sideways) " " + stringResource(R.string.players_sideways_suffix) else "") + battery,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                if (active.size > 1) {
                    Text(
                        "⋮⋮", Modifier.padding(horizontal = 8.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold,
                    )
                }
            }
            val halves = p.sources.filter { it.startsWith("L:") || it.startsWith("R:") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (halves.size == 2) OutlinedButton(onClick = { onAction("split", p.slot, 0) }) { Text(stringResource(R.string.players_split)) }
                if (halves.size == 1 && halves[0] !in p.sideways) {
                    OutlinedButton(onClick = { onAction("sideways", p.slot, 0) }) { Text(stringResource(R.string.players_sideways)) }
                }
            }
            if (halves.size == 1 && halves[0] !in p.sideways && p.sources.size == 1) {
                Text(
                    stringResource(R.string.players_single_hint),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (halves.size == 1 && halves[0] in p.sideways) {
                    OutlinedButton(onClick = { onAction("upright", p.slot, 0) }) {
                        Text(androidx.compose.ui.res.stringResource(com.omnipad.R.string.players_upright))
                    }
                }
                if (pair != null && p.slot == pair.first) {
                    OutlinedButton(onClick = { onAction("pair", pair.first, pair.second) }) { Text(stringResource(R.string.players_pair)) }
                }
            }
        }
    }
    Text(
        stringResource(R.string.players_gestures_hint),
        style = MaterialTheme.typography.bodySmall,
    )
}
