package dev.megh.core.drive

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class DriveClientTest {

    private val server = MockWebServer()

    /** Hands out "old" until refreshed, then "new"; records what it was told. */
    private class FakeTokens : TokenProvider {
        var current = "old"
        val rejected = mutableListOf<String>()
        override fun accessToken() = current
        override fun refresh(rejected: String): String {
            this.rejected += rejected
            current = "new"
            return current
        }
    }

    private val tokens = FakeTokens()
    private lateinit var client: DriveClient

    private val oneVideo = """{"files":[{"id":"f1","name":"a.mkv","mimeType":"video/x-matroska"}]}"""

    @Before
    fun setUp() {
        server.start()
        client = DriveClient(OkHttpClient(), tokens, server.url("/drive/v3").toString().trimEnd('/'))
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun `watch history lives in the hidden app-data folder`() {
        server.enqueue(MockResponse().setBody("""{"files":[]}"""))
        assertEquals(null, client.findAppData("megh-watch-history.json"))
        val find = server.takeRequest()
        assertTrue(find.path!!.contains("spaces=appDataFolder"))

        server.enqueue(MockResponse().setBody("""{"id":"h1"}"""))
        assertEquals("h1", client.createAppData("megh-watch-history.json", """{"a":1}"""))
        val create = server.takeRequest()
        assertEquals("POST", create.method)
        assertTrue(create.path!!.startsWith("/upload/drive/v3/files?uploadType=multipart"))
        val body = create.body.readUtf8()
        assertTrue(body.contains(""""parents":["appDataFolder"]"""))
        assertTrue(body.contains("""{"a":1}"""))

        server.enqueue(MockResponse().setBody("{}"))
        client.updateAppData("h1", """{"a":2}""")
        val update = server.takeRequest()
        assertEquals("PATCH", update.method)
        assertEquals("/upload/drive/v3/files/h1?uploadType=media", update.path)
    }

    @Test
    fun `a missing permission is reported with its HTTP code`() {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":{"message":"insufficient scope"}}"""))
        val error = runCatching { client.findAppData("x") }.exceptionOrNull() as DriveApiException
        assertEquals(403, error.code)
    }

    @Test
    fun `per-file access can't see My Drive's root, which isn't an error`() {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":{"message":"File not found: root"}}"""))
        assertEquals(null, client.rootFolderId())
    }

    @Test
    fun `401 refreshes the token once and retries`() {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setBody(oneVideo))

        val page = client.listMedia()

        assertEquals("f1", page.files.single().id)
        assertEquals(listOf("old"), tokens.rejected)
        assertEquals("Bearer old", server.takeRequest().getHeader("Authorization"))
        assertEquals("Bearer new", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun `success needs no refresh`() {
        server.enqueue(MockResponse().setBody(oneVideo))

        client.listMedia()

        assertTrue(tokens.rejected.isEmpty())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `second 401 is an error, not a loop`() {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(401).setBody("revoked"))

        try {
            client.listMedia()
            fail("expected DriveApiException")
        } catch (e: DriveApiException) {
            assertTrue(e.message!!.contains("401"))
        }
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `other errors are not retried`() {
        server.enqueue(MockResponse().setResponseCode(403).setBody("rateLimitExceeded"))

        try {
            client.listMedia()
            fail("expected DriveApiException")
        } catch (e: DriveApiException) {
            assertTrue(e.message!!.contains("403"))
        }
        assertTrue(tokens.rejected.isEmpty())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `pdf streams to the supplied destination`() {
        val data = ByteArray(128000) { (it % 251).toByte() }
        server.enqueue(MockResponse().setBody(okio.Buffer().write(data)))
        val output = java.io.ByteArrayOutputStream()
        client.downloadTo("pdf", output)
        assertTrue(data.contentEquals(output.toByteArray()))
    }

    @Test
    fun `photo download returns bytes and also retries a 401`() {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setBody(okio.Buffer().write(byteArrayOf(1, 2, 3))))

        val bytes = client.download("photo1")

        assertTrue(bytes.contentEquals(byteArrayOf(1, 2, 3)))
        server.takeRequest()
        assertEquals("/drive/v3/files/photo1?alt=media&supportsAllDrives=true", server.takeRequest().path)
    }
}
