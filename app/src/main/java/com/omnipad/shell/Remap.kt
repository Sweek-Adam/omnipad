package com.omnipad.shell

/**
 * A remap profile: logical button → logical button (0 = none), stick swap and Y inversions.
 * Unlisted buttons keep their meaning. Text form: "A=B;SL=NONE;swap=1;invLY=0;invRY=1".
 */
class Remap(
    val map: Map<Int, Int>,
    val swapSticks: Boolean,
    val invertLeftY: Boolean,
    val invertRightY: Boolean,
) {
    fun apply(input: PadInput): PadInput {
        var b = 0
        var bit = 1
        while (bit != 0 && bit <= Btn.C) {
            if (input.buttons and bit != 0) b = b or (map[bit] ?: bit)
            bit = bit shl 1
        }
        var lx = input.lx; var ly = input.ly; var rx = input.rx; var ry = input.ry
        if (swapSticks) { lx = input.rx; ly = input.ry; rx = input.lx; ry = input.ly }
        if (invertLeftY) ly = -ly
        if (invertRightY) ry = -ry
        return input.copy(buttons = b, lx = lx, ly = ly, rx = rx, ry = ry)
    }

    fun serialize(): String {
        val parts = map.entries.sortedBy { it.key }.mapNotNull { (from, to) ->
            val f = NAMES[from] ?: return@mapNotNull null
            "$f=${if (to == 0) "NONE" else NAMES[to] ?: return@mapNotNull null}"
        }.toMutableList()
        parts += "swap=${if (swapSticks) 1 else 0}"
        parts += "invLY=${if (invertLeftY) 1 else 0}"
        parts += "invRY=${if (invertRightY) 1 else 0}"
        return parts.joinToString(";")
    }

    companion object {
        val NAMES: Map<Int, String> = linkedMapOf(
            Btn.A to "A", Btn.B to "B", Btn.X to "X", Btn.Y to "Y", Btn.L to "L", Btn.R to "R",
            Btn.ZL to "ZL", Btn.ZR to "ZR", Btn.MINUS to "MINUS", Btn.PLUS to "PLUS", Btn.HOME to "HOME",
            Btn.CAPTURE to "CAPTURE", Btn.LS to "LS", Btn.RS to "RS", Btn.UP to "UP", Btn.DOWN to "DOWN",
            Btn.LEFT to "LEFT", Btn.RIGHT to "RIGHT", Btn.SL to "SL", Btn.SR to "SR", Btn.C to "C",
        )
        private val BY_NAME = NAMES.entries.associate { it.value to it.key }

        val IDENTITY = Remap(emptyMap(), false, false, false)

        /** Anything unreadable is skipped; empty or invalid text gives [IDENTITY]. */
        fun parse(text: String): Remap {
            if (text.isBlank()) return IDENTITY
            val map = HashMap<Int, Int>()
            var swap = false; var invL = false; var invR = false
            for (part in text.split(';')) {
                val kv = part.split('=')
                if (kv.size != 2) continue
                val (k, v) = kv[0].trim() to kv[1].trim()
                when (k) {
                    "swap" -> swap = v == "1"
                    "invLY" -> invL = v == "1"
                    "invRY" -> invR = v == "1"
                    else -> {
                        val from = BY_NAME[k] ?: continue
                        val to = if (v == "NONE") 0 else BY_NAME[v] ?: continue
                        map[from] = to
                    }
                }
            }
            return Remap(map, swap, invL, invR)
        }
    }
}
