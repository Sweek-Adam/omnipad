package com.omnipad

import com.omnipad.ui.PlayerRow

/** Lowest battery level among a player's controllers (the one that runs out first), null when none is known. */
fun lowestBattery(p: PlayerRow, batteries: Map<String, Int>): Int? = p.sources.mapNotNull { batteries[it] }.minOrNull()

/**
 * One entry per player that has at least one controller, by slot, each written by [format] from the player and its
 * [lowestBattery]. The widget joins them with " · " ("P1 94 % · P2 72 %"), the notification with new lines.
 */
fun playerSummaries(players: List<PlayerRow>, batteries: Map<String, Int>, format: (PlayerRow, Int?) -> String): List<String> =
    players.filter { it.sources.isNotEmpty() }.sortedBy { it.slot }.map { format(it, lowestBattery(it, batteries)) }

/**
 * Delay before pushing a widget update: none when the last push ([lastMs], -1 = never) is at least [minIntervalMs]
 * old, else the time left, so a change is always sent but never more often than that.
 */
fun widgetUpdateDelay(lastMs: Long, nowMs: Long, minIntervalMs: Long): Long =
    if (lastMs < 0) 0 else (lastMs + minIntervalMs - nowMs).coerceIn(0, minIntervalMs)
