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
import androidx.compose.material3.TextButton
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
data class PlayerRow(val slot: Int, val sources: List<String>, val sideways: Set<String>)

fun parsePlayers(json: String): List<PlayerRow> = runCatching {
    val arr = JSONArray(json)
    (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        fun list(name: String) = o.getJSONArray(name).let { a -> (0 until a.length()).map { a.getString(it) } }
        PlayerRow(o.getInt("slot"), list("sources"), list("sideways").toSet())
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

fun sourceLabel(context: Context, key: String): String = context.getString(
    when {
        key.startsWith("L:jc2") -> R.string.players_source_jc2_left
        key.startsWith("R:jc2") -> R.string.players_source_jc2_right
        key.startsWith("L:jc1") -> R.string.players_source_jc1_left
        key.startsWith("R:jc1") -> R.string.players_source_jc1_right
        else -> R.string.players_source_pad
    },
)

/**
 * Players list with the actions the user needs, plus a reminder of the controller gestures.
 * [onAction] receives ("split" | "pair" | "move" | "sideways", a, b).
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
    for (p in players) {
        if (p.sources.isEmpty()) continue
        val isJoycon = p.sources.all { it.startsWith("L:") || it.startsWith("R:") }
        val color = if (isJoycon) FamilyColors.forJoyCons(p.sources) else FamilyColors.Other
        TintedBlock(color = color) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.players_slot_badge, p.slot), color = Color.White, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    for (s in p.sources) {
                        val battery = batteries[s]?.let { "  ·  $it %" } ?: ""
                        Text(
                            sourceLabel(context, s) + (if (s in p.sideways) " " + stringResource(R.string.players_sideways_suffix) else "") + battery,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                if (p.slot > 1) TextButton(onClick = { onAction("move", p.slot, -1) }) { Text("↑") }
                if (p.slot < players.size) TextButton(onClick = { onAction("move", p.slot, 1) }) { Text("↓") }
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
