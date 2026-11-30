package com.omnipad.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ControllerKindTest {
    private val none = emptyMap<String, String>()

    @Test fun leftJoyCon1() = assertEquals(ControllerKind(IconShape.LEFT), controllerKind(listOf("L:jc1:a"), none, emptySet()))
    @Test fun rightJoyCon2() =
        assertEquals(ControllerKind(IconShape.RIGHT, gen2 = true), controllerKind(listOf("R:jc2:b"), none, emptySet()))
    @Test fun pairOfJoyCon2() =
        assertEquals(ControllerKind(IconShape.PAIR, gen2 = true), controllerKind(listOf("L:jc2:a", "R:jc2:b"), none, emptySet()))
    @Test fun mixedGenerationPair_hasNoBadge() =
        assertEquals(ControllerKind(IconShape.PAIR), controllerKind(listOf("L:jc1:a", "R:jc2:b"), none, emptySet()))
    @Test fun cloneMakesItCompatible() = assertEquals(
        ControllerKind(IconShape.PAIR, compatible = true),
        controllerKind(listOf("L:jc1:a", "R:jc1:b"), none, setOf("R:jc1:b")),
    )
    @Test fun dualSense() = assertEquals(
        ControllerKind(IconShape.DUALSENSE, family = "playstation"),
        controllerKind(listOf("F:pad:1"), mapOf("F:pad:1" to "playstation"), emptySet()),
    )
    @Test fun xbox() = assertEquals(IconShape.XBOX, controllerKind(listOf("F:pad:1"), mapOf("F:pad:1" to "xbox"), emptySet()).shape)
    @Test fun unknownPad_isGeneric() = assertEquals(IconShape.GENERIC, controllerKind(listOf("F:pad:1"), none, emptySet()).shape)
    @Test fun mergeAllMix_isGeneric() = assertEquals(
        IconShape.GENERIC,
        controllerKind(listOf("L:jc1:a", "F:pad:1"), mapOf("F:pad:1" to "xbox"), emptySet()).shape,
    )

    @Test fun types() {
        assertEquals(ControllerType.SWITCH1, controllerType(listOf("L:jc1:a"), none, emptySet()))
        assertEquals(ControllerType.SWITCH2, controllerType(listOf("L:jc2:a", "R:jc2:b"), none, emptySet()))
        assertEquals(ControllerType.SWITCH1, controllerType(listOf("L:jc1:a", "R:jc2:b"), none, emptySet()))
        assertEquals(ControllerType.COMPATIBLE, controllerType(listOf("L:jc1:a"), none, setOf("L:jc1:a")))
        assertEquals(ControllerType.PLAYSTATION, controllerType(listOf("F:p"), mapOf("F:p" to "playstation"), emptySet()))
        assertEquals(ControllerType.STADIA, controllerType(listOf("F:p"), mapOf("F:p" to "stadia"), emptySet()))
        assertEquals(ControllerType.SWITCH1, controllerType(listOf("F:p"), mapOf("F:p" to "nintendo"), emptySet()))
        assertEquals(ControllerType.OTHER, controllerType(listOf("F:p"), none, emptySet()))
    }
}
