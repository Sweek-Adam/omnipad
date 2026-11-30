package com.omnipad.update

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpStatusTest {
    @Test fun ok_isNoError() = assertNull(httpError(200, rateLimited = false))
    @Test fun forbiddenWithNoRemaining_isRateLimited() = assertTrue(httpError(403, rateLimited = true) is UpdateError.RateLimited)
    @Test fun tooManyRequests_isRateLimited() = assertTrue(httpError(429, rateLimited = false) is UpdateError.RateLimited)
    @Test fun tooManyRequestsWithNoRemaining_isRateLimited() = assertTrue(httpError(429, rateLimited = true) is UpdateError.RateLimited)
    @Test fun notFound_isNotFound() = assertTrue(httpError(404, rateLimited = false) is UpdateError.NotFound)
    @Test fun forbiddenWithRemaining_isNetwork() = assertTrue(httpError(403, rateLimited = false) is UpdateError.Network)
    @Test fun unauthorized_isNetwork() = assertTrue(httpError(401, rateLimited = false) is UpdateError.Network)
    @Test fun serverError_isNetwork() = assertTrue(httpError(502, rateLimited = false) is UpdateError.Network)
    @Test fun messages_areNeverNull() {
        val all = listOf(UpdateError.RateLimited(), UpdateError.NotFound(), UpdateError.Network("x"), UpdateError.NoRelease())
        for (e in all) assertTrue(!e.message.isNullOrBlank())
    }
}
