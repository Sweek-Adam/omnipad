package com.omnipad.ui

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONArray

/** One player as shown in the "Joueurs" card. */
data class PlayerRow(val slot: Int, val sources: List<String>, val sideways: Set<String>)

fun parsePlayers(json: String): List<PlayerRow> = runCatching {
    val arr = JSONArray(json)
    (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        fun list(name: String) = o.getJSONArray(name).let { a -> (0 until a.length()).map { a.getString(it) } }
        PlayerRow(o.getInt("slot"), list("sources"), list("sideways").toSet())
    }
}.getOrDefault(emptyList())

/** "L:jc2" → "Joy-Con 2 gauche", "F:pad:…" → "Manette". */
fun sourceLabel(key: String): String = when {
    key.startsWith("L:jc2") -> "Joy-Con 2 gauche"
    key.startsWith("R:jc2") -> "Joy-Con 2 droite"
    key.startsWith("L:jc1") -> "Joy-Con 1 gauche"
    key.startsWith("R:jc1") -> "Joy-Con 1 droite"
    else -> "Manette"
}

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
    val active = players.filter { it.sources.isNotEmpty() }
    if (!running) {
        Text("Démarrez OmniPad pour voir les joueurs.", style = MaterialTheme.typography.bodySmall)
    } else if (active.isEmpty()) {
        Text("Aucune manette connectée pour l'instant.", style = MaterialTheme.typography.bodySmall)
    }
    // Two sideways halves of opposite sides can be paired again.
    val sidewaysLeft = active.firstOrNull { p -> p.sources.any { it.startsWith("L:") && it in p.sideways } }
    val sidewaysRight = active.firstOrNull { p -> p.sources.any { it.startsWith("R:") && it in p.sideways } }
    for (p in players) {
        if (p.sources.isEmpty()) continue
        val isJoycon = p.sources.all { it.startsWith("L:") || it.startsWith("R:") }
        val color = if (isJoycon) FamilyColors.JoyCon else FamilyColors.Other
        TintedBlock(color = color) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
                    Text("J${p.slot}", color = Color.White, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    for (s in p.sources) {
                        val battery = batteries[s]?.let { "  ·  $it %" } ?: ""
                        Text(
                            sourceLabel(s) + (if (s in p.sideways) " (horizontale)" else "") + battery,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                if (p.slot > 1) TextButton(onClick = { onAction("move", p.slot, -1) }) { Text("↑") }
                if (p.slot < players.size) TextButton(onClick = { onAction("move", p.slot, 1) }) { Text("↓") }
            }
            val halves = p.sources.filter { it.startsWith("L:") || it.startsWith("R:") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (halves.size == 2) OutlinedButton(onClick = { onAction("split", p.slot, 0) }) { Text("Séparer") }
                if (halves.size == 1 && halves[0] !in p.sideways) {
                    OutlinedButton(onClick = { onAction("sideways", p.slot, 0) }) { Text("Horizontale") }
                }
            }
            if (halves.size == 1 && halves[0] !in p.sideways && p.sources.size == 1) {
                Text(
                    "Joy-Con seule - maintenez SL+SR pour la passer à l'horizontale",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (p == sidewaysLeft && sidewaysRight != null && sidewaysRight != p) {
                    OutlinedButton(onClick = { onAction("pair", p.slot, sidewaysRight.slot) }) { Text("Associer") }
                }
            }
        }
    }
    Text(
        "Sur les manettes : maintenir SL+SR pour séparer une paire · maintenir L+R sur deux Joy-Con " +
            "horizontales pour les associer.",
        style = MaterialTheme.typography.bodySmall,
    )
}
