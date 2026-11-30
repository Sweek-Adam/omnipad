package com.omnipad.ui.pairing

import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import com.omnipad.R
import com.omnipad.ui.ControllerKind
import com.omnipad.ui.IconShape

/** OmniPad source (Settings > Source controllers) a controller kind needs on. */
enum class PairingSource(@StringRes val label: Int) {
    SWITCH1(R.string.card_sources_switch1),
    SWITCH2(R.string.card_sources_switch2),
    GAMEPADS(R.string.card_sources_gamepads);

    /** Whether this source is on, given the saved Switch 1 / Switch 2 / other controllers toggles. */
    fun isOn(s1: Boolean, s2: Boolean, pads: Boolean): Boolean = when (this) {
        SWITCH1 -> s1
        SWITCH2 -> s2
        GAMEPADS -> pads
    }
}

/** A button to press on the drawing, in the 56 x 56 grid of ControllerIcon. */
data class Spot(val x: Float, val y: Float)

/**
 * A kind of controller in the pairing help: name, list icon, drawing (with the [spots] to press pulsing), numbered
 * [steps] (string-array), the button(s) to press ([press]), the OmniPad [source] it needs and whether it is paired in
 * Android's Bluetooth settings ([systemPairing]; a Joy-Con 2 is not: OmniPad connects to it itself over BLE).
 */
enum class PairingKind(
    @StringRes val title: Int,
    @StringRes val subtitle: Int,
    val icon: ControllerKind,
    val art: ControllerKind,
    val spots: List<Spot>,
    @StringRes val press: Int,
    @ArrayRes val steps: Int,
    val source: PairingSource,
    val systemPairing: Boolean = true,
) {
    JOYCON1(
        R.string.pair_joycon1, R.string.pair_joycon1_sub, ControllerKind(IconShape.PAIR), ControllerKind(IconShape.LEFT),
        listOf(RAIL_SYNC), R.string.pair_press_sync, R.array.pair_steps_joycon1, PairingSource.SWITCH1,
    ),
    JOYCON2(
        R.string.pair_joycon2, R.string.pair_joycon2_sub, ControllerKind(IconShape.PAIR, gen2 = true),
        ControllerKind(IconShape.LEFT, gen2 = true), listOf(RAIL_SYNC), R.string.pair_press_sync, R.array.pair_steps_joycon2,
        PairingSource.SWITCH2, systemPairing = false,
    ),
    DUALSENSE(
        R.string.pair_dualsense, R.string.pair_dualsense_sub, PLAYSTATION, PLAYSTATION, listOf(Spot(16f, 20f), PS_BUTTON),
        R.string.pair_press_dualsense, R.array.pair_steps_dualsense, PairingSource.GAMEPADS,
    ),
    DUALSHOCK4(
        R.string.pair_dualshock4, R.string.pair_dualshock4_sub, PLAYSTATION, PLAYSTATION, listOf(Spot(16f, 20f), PS_BUTTON),
        R.string.pair_press_dualshock4, R.array.pair_steps_dualshock4, PairingSource.GAMEPADS,
    ),
    XBOX(
        R.string.pair_xbox, R.string.pair_xbox_sub, XBOX_KIND, XBOX_KIND, listOf(Spot(28f, 21f), Spot(22f, 15f)),
        R.string.pair_press_xbox, R.array.pair_steps_xbox, PairingSource.GAMEPADS,
    ),
    OTHER(
        R.string.pair_other, R.string.pair_other_sub, ControllerKind(IconShape.GENERIC), ControllerKind(IconShape.GENERIC),
        listOf(Spot(28f, 18f)), R.string.pair_press_other, R.array.pair_steps_other, PairingSource.GAMEPADS,
    ),
    COMPATIBLE(
        R.string.pair_compatible, R.string.pair_compatible_sub, ControllerKind(IconShape.PAIR, compatible = true),
        ControllerKind(IconShape.LEFT, compatible = true), listOf(RAIL_SYNC), R.string.pair_press_sync,
        R.array.pair_steps_compatible, PairingSource.SWITCH1,
    ),
}

/** SYNC button on the rail of a left Joy-Con (its flat side), above the player lights. */
private val RAIL_SYNC get() = Spot(36f, 19f)
private val PS_BUTTON get() = Spot(28f, 32f)
private val PLAYSTATION get() = ControllerKind(IconShape.DUALSENSE, family = "playstation")
private val XBOX_KIND get() = ControllerKind(IconShape.XBOX, family = "xbox")
