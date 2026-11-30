package com.omnipad.shell

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProcessOutputTest {
    @Test fun output_isReturned() {
        assertArrayEquals("hi\n".toByteArray(), processOutput(listOf("echo", "hi"), 5000))
    }

    @Test fun hangingCommand_isDestroyedAfterTheTimeout() {
        val start = System.nanoTime()
        assertEquals(null, processOutput(listOf("sleep", "20"), 300))
        assertTrue("took too long", (System.nanoTime() - start) / 1_000_000 < 5000)
    }

    @Test fun failureOrNoOutput_isNull() {
        assertEquals(null, processOutput(listOf("false"), 5000))
        assertEquals(null, processOutput(listOf("true"), 5000))
        assertEquals(null, processOutput(listOf("/no/such/binary"), 5000))
    }
}
