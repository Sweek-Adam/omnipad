package com.omnipad.shell

/**
 * Emulated type per player (C6): players without an entry follow the global type. Text form "2:1,3:2"
 * (player:Profile id, sorted by player; "" = every player follows), saved in the "playerTypes" preference.
 */
private val PLAYER_SLOTS = 1..4
private val TYPE_IDS = Profile.XBOX..Profile.SWITCH_PRO

/** Overrides read from [encodePlayerTypes] text; broken entries (and later duplicates of a player) are skipped. */
fun parsePlayerTypes(text: String): Map<Int, Int> {
    val out = LinkedHashMap<Int, Int>()
    for (part in text.split(',')) {
        val (slot, type) = part.split(':').takeIf { it.size == 2 }?.let { it[0].trim().toIntOrNull() to it[1].trim().toIntOrNull() }
            ?: continue
        if (slot == null || type == null || slot !in PLAYER_SLOTS || type !in TYPE_IDS || slot in out) continue
        out[slot] = type
    }
    return out
}

fun encodePlayerTypes(types: Map<Int, Int>): String =
    types.entries.filter { it.key in PLAYER_SLOTS && it.value in TYPE_IDS }.sortedBy { it.key }
        .joinToString(",") { "${it.key}:${it.value}" }

/** Type player [slot]'s virtual pad has: its override, else the [global] type. */
fun effectiveType(global: Int, types: Map<Int, Int>, slot: Int): Int = types[slot] ?: global

/** [types] with player [slot] set to [type] (null = follows the global type again). */
fun withPlayerType(types: Map<Int, Int>, slot: Int, type: Int?): Map<Int, Int> =
    if (type == null) types - slot else types + (slot to type)

/**
 * Pads to recreate, in this order, when the overrides go from [old] to [new] ([cursorChanged]: player 1's pointer
 * mode changed). From the lowest existing player whose type changes, every existing player after it too: Android
 * then still sees the pads in player order.
 */
fun padsToRecreate(existing: Set<Int>, global: Int, old: Map<Int, Int>, new: Map<Int, Int>, cursorChanged: Boolean): List<Int> {
    val changed = existing.filter { effectiveType(global, old, it) != effectiveType(global, new, it) || (it == 1 && cursorChanged) }
    val first = changed.minOrNull() ?: return emptyList()
    return existing.filter { it >= first }.sorted()
}
