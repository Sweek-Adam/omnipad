package com.omnipad.update

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpStatusTest {
    @Test fun ok_isNoError() = assertNull(httpError(200, fromApi = true, rateLimited = false))
    @Test fun apiUnauthorized_isTokenRejected() = assertTrue(httpError(401, fromApi = true, rateLimited = false) is UpdateError.TokenRejected)
    @Test fun apiNotFound_isTokenRejected() = assertTrue(httpError(404, fromApi = true, rateLimited = false) is UpdateError.TokenRejected)
    @Test fun rateLimit_isNotTokenRejected() = assertTrue(httpError(403, fromApi = true, rateLimited = true) is UpdateError.Network)
    @Test fun tooManyRequests_isNetwork() = assertTrue(httpError(429, fromApi = true, rateLimited = false) is UpdateError.Network)
    @Test fun secondHop403_isNetwork() = assertTrue(httpError(403, fromApi = false, rateLimited = false) is UpdateError.Network)
    @Test fun messages_areNeverNull() {
        for (e in listOf(UpdateError.TokenRejected(), UpdateError.Network("x"), UpdateError.NoRelease())) assertTrue(!e.message.isNullOrBlank())
    }
}
