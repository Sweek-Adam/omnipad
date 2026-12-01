package com.omnipad

import com.omnipad.shell.Profile
import com.omnipad.shell.effectiveType
import com.omnipad.shell.parsePlayerTypes

/** Pointer mode sent to the shell: only player 1 has it, and the touchpad exists only on its PS5 type. */
fun cursorFor(profileId: Int, playerTypes: String, savedCursor: Int): Int =
    if (effectiveType(profileId, parsePlayerTypes(playerTypes), 1) == Profile.DUALSENSE) savedCursor else 0
