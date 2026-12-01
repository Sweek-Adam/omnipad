package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class AnnounceValueTest {
    @Test fun upFromRest() = assertEquals(8, announceValue(0, 8, 255))
    @Test fun triggerFullyPressed_goesDown() = assertEquals(247, announceValue(255, 8, 255))
    @Test fun stickPushedRight_goesLeft() = assertEquals(30767, announceValue(32767, 2000, 32767))
}
