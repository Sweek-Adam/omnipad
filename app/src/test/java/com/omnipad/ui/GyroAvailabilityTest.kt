package com.omnipad.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GyroAvailabilityTest {
    private val xbox = "F:pad:/dev/input/event9"
    private val ds = "F:pad:/dev/input/event11"

    @Test fun noController_stillOffered() {
        assertTrue(gyroCalibrationAvailable(emptyList()))
        assertTrue(gyroCalibrationAvailable(listOf(PlayerRow(1, emptyList(), emptySet()))))
    }

    @Test fun onlyControllersWithoutMotion_greyed() {
        assertFalse(gyroCalibrationAvailable(listOf(PlayerRow(1, listOf(xbox), emptySet(), mapOf(xbox to "xbox")))))
    }

    @Test fun oneControllerWithMotion_offered() {
        val players = listOf(
            PlayerRow(1, listOf(xbox), emptySet(), mapOf(xbox to "xbox")),
            PlayerRow(2, listOf(ds), emptySet(), mapOf(ds to "playstation"), motion = setOf(ds)),
        )
        assertTrue(gyroCalibrationAvailable(players))
    }
}
