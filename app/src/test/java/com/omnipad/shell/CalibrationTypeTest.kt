package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CalibrationTypeTest {
    @Test fun joyCons_keepTheirSideAndGeneration() {
        assertEquals("jc2L", calibrationType("L:jc2", "other", 0, 0, ""))
        assertEquals("jc1R", calibrationType("R:jc1:/dev/input/event6", "other", 0x057e, 0x2007, "aa:bb:cc:dd:ee:ff"))
    }

    @Test fun knownFamilies_onePerModel() {
        val dualSense = calibrationType("F:pad:/dev/input/event9", "playstation", 0x054c, 0x0ce6, "11:22:33:44:55:66")
        val ds4 = calibrationType("F:pad:/dev/input/event9", "playstation", 0x054c, 0x09cc, "11:22:33:44:55:66")
        val xbox = calibrationType("F:pad:/dev/input/event9", "xbox", 0x045e, 0x0b13, "")
        assertEquals("playstation-054c-0ce6", dualSense)
        assertNotEquals(dualSense, ds4)
        assertEquals("xbox-045e-0b13", xbox)
        // Two DualSense pads share the calibration whatever their address.
        assertEquals(dualSense, calibrationType("F:pad:/dev/input/event12", "playstation", 0x054c, 0x0ce6, "99:88:77:66:55:44"))
    }

    @Test fun otherControllers_onePerDevice() {
        val a = calibrationType("F:pad:/dev/input/event9", "other", 0x2dc8, 0x6012, "E4:17:D8:00:00:01")
        val b = calibrationType("F:pad:/dev/input/event10", "other", 0x2dc8, 0x6012, "E4:17:D8:00:00:02")
        assertEquals("other-e417d8000001", a)
        assertNotEquals(a, b)
    }

    @Test fun otherWithoutAddress_fallsBackToModel() {
        assertEquals("other-2dc8-6012", calibrationType("F:pad:/dev/input/event9", "other", 0x2dc8, 0x6012, ""))
    }

    @Test fun typesNeverHoldSeparators() {
        val t = calibrationType("F:pad:x", "other", 1, 2, "we;ird=id.x")
        assertEquals(false, t.contains(';') || t.contains('=') || t.contains('.'))
    }

    @Test fun labels_roundTrip() {
        val l = CalibrationLabels(mapOf("playstation-054c-0ce6" to "DualSense Wireless Controller", "other-1" to "Pad; v=2.0"))
        val back = CalibrationLabels.parse(l.serialize())
        assertEquals("DualSense Wireless Controller", back.labels["playstation-054c-0ce6"])
        assertEquals("Pad  v 2.0", back.labels["other-1"])
    }
}
