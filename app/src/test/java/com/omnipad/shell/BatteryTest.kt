package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryTest {
    @Test fun fullVoltage_is100() = assertEquals(100, jc2BatteryPercent(4200))
    @Test fun midpoint_interpolates() = assertTrue(jc2BatteryPercent(3750) in 42..43)
    @Test fun outOfRange_isClamped() {
        assertEquals(0, jc2BatteryPercent(0))
        assertEquals(100, jc2BatteryPercent(65535))
    }
    @Test fun levels_map() {
        assertEquals(5, levelToPercent("Critical"))
        assertEquals(100, levelToPercent("Full"))
        assertNull(levelToPercent("Unknown"))
    }
}

class BatteryAlertsTest {
    @Test fun onlyOncePerController() {
        val a = BatteryAlerts()
        assertTrue(a.check("L:jc2", 14))
        assertFalse(a.check("L:jc2", 13))
        assertFalse(a.check("L:jc2", 16))
        assertFalse(a.check("L:jc2", 14))
    }

    @Test fun rearmsAboveHysteresis() {
        val a = BatteryAlerts()
        a.check("L:jc2", 10)
        a.check("L:jc2", 30)
        assertTrue(a.check("L:jc2", 12))
    }
}

class BatterySmootherTest {
    @Test fun noisyVoltage_givesSingleAlert() {
        val sm = BatterySmoother()
        val alerts = BatteryAlerts()
        var count = 0
        // ~3620 mV (just under 15 %) with ±60 mV of rumble sag/recovery, one sample per second for 5 minutes
        for (i in 0 until 300) {
            val mv = 3620 + if (i % 2 == 0) 60 else -60
            if (alerts.check("L:jc2", sm.add(mv))) count++
        }
        assertEquals(1, count)
    }

    @Test fun percent_isQuantisedTo5() {
        val sm = BatterySmoother()
        val p = sm.add(3750)
        assertEquals(0, p % 5)
    }
}
