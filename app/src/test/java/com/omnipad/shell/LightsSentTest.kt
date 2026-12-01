package com.omnipad.shell

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LightsSentTest {
    @Test fun sentOncePerPlayer_aFailedSendIsRetriedNextTime() {
        val sent = LightsSent()
        assertTrue(sent.claim("F:pad:9", 1))
        sent.failed("F:pad:9", 1) // Android id not resolved yet
        assertTrue(sent.claim("F:pad:9", 1)) // retried at the next reroute
        assertFalse(sent.claim("F:pad:9", 1))
        assertTrue(sent.claim("F:pad:9", 2))
    }

    @Test fun lateFailureOfAnOlderPlayerKeepsTheNewerOne() {
        val sent = LightsSent()
        sent.claim("F:pad:9", 1)
        sent.claim("F:pad:9", 2)
        sent.failed("F:pad:9", 1)
        assertFalse(sent.claim("F:pad:9", 2))
    }

    @Test fun forgottenKeySentAgain() {
        val sent = LightsSent()
        sent.claim("F:pad:9", 1)
        sent.forget("F:pad:9")
        assertTrue(sent.claim("F:pad:9", 1))
        sent.clear()
        assertTrue(sent.claim("F:pad:9", 1))
    }
}
