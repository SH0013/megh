package dev.megh.core

import dev.megh.core.auth.AccountExpiredException
import dev.megh.core.auth.TokenRefreshException
import dev.megh.core.auth.TokenRefresher
import dev.megh.core.drive.DriveApiException
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.net.UnknownHostException

class AccessErrorTest {

    @Test
    fun `failures map to plain language`() {
        assertEquals(AccessError.RECONNECT, AccessError.from(AccountExpiredException("x")))
        assertEquals(AccessError.RECONNECT, AccessError.from(DriveApiException("x", 401)))
        assertEquals(AccessError.QUOTA, AccessError.from(DriveApiException("userRateLimitExceeded", 403)))
        assertEquals(AccessError.QUOTA, AccessError.from(DriveApiException("slow down", 429)))
        assertEquals(AccessError.NOT_ALLOWED, AccessError.from(DriveApiException("forbidden", 403)))
        assertEquals(AccessError.NETWORK, AccessError.from(UnknownHostException("oauth2.googleapis.com")))
        assertEquals(AccessError.NETWORK, AccessError.from(TokenRefreshException("x", UnknownHostException())))
        assertEquals(AccessError.UNKNOWN, AccessError.from(IllegalStateException("boom")))
        assertEquals(AccessError.NOT_APPROVED, AccessError.fromOAuth("access_denied"))
    }

    @Test
    fun `messages never carry raw details`() {
        AccessError.entries.forEach { assertFalse(it.name, it.message.contains("HTTP") || it.message.contains("Exception")) }
    }

    @Test
    fun `invalid_grant becomes AccountExpiredException, other failures stay generic`() {
        val server = MockWebServer()
        server.start()
        try {
            val refresher = TokenRefresher(OkHttpClient(), "client", tokenUrl = server.url("/token").toString())
            server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"invalid_grant"}"""))
            assertThrows(AccountExpiredException::class.java) { refresher.refresh("rt") }
            server.enqueue(MockResponse().setResponseCode(500).setBody("oops"))
            val generic = assertThrows(TokenRefreshException::class.java) { refresher.refresh("rt") }
            assertFalse(generic is AccountExpiredException)
        } finally {
            server.shutdown()
        }
    }
}
