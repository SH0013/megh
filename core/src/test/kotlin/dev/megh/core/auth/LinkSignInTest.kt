package dev.megh.core.auth

import okhttp3.RequestBody.Companion.toRequestBody

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.ByteString.Companion.encodeUtf8
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.interfaces.ECPrivateKey
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.security.spec.PKCS8EncodedKeySpec

class LinkSignInTest {

    /** Made by site/link-crypto.js in Node's WebCrypto: the page's exact output. */
    private object Vector {
        const val PKCS8 = "MIGHAgEAMBMGByqGSM49AgEGCCqGSM49AwEHBG0wawIBAQQglabsXdtN66YojjKw8seaYNLtUhYM_aCdQ9uUkg7XdIihRANCAAQmjaqoqIuYMmKVVNKrfDDu7iSorXNR7dxuiSsElHI1HqdvU9Tkz9ueWJ1_dLj4cWkoG9rvAFK59YUt_I9eD8Tn"
        const val RAW = "BCaNqqioi5gyYpVU0qt8MO7uJKitc1Ht3G6JKwSUcjUep29T1OTP255YnX90uPhxaSgb2u8AUrn1hS38j14PxOc"
        const val EPK = "BFSb06bUfp-VOs-KERmY7Yycg3kJ0UdlJBTWHdEIJjuHMWQ5PwjhlI5KMREx3UdD0Rgds23CPYQGl0G3OeX6Nws"
        const val IV = "ddXG2YjqtKgnO5hR"
        const val CT = "qVTmqEMTa6s56THFanJG6eDLvUUu7JwJ0bY8GgS9cMswULgqCFhuj6Ve"
        const val PLAIN = "4/0AVGzR1Example-auth-code"
        const val CODE = "K7QM2XPA"
    }

    private fun vectorKeys(): KeyPair {
        val factory = KeyFactory.getInstance("EC")
        val private = factory.generatePrivate(PKCS8EncodedKeySpec(LinkCrypto.fromBase64Url(Vector.PKCS8)!!)) as ECPrivateKey
        val raw = LinkCrypto.fromBase64Url(Vector.RAW)!!
        val point = ECPoint(BigInteger(1, raw.copyOfRange(1, 33)), BigInteger(1, raw.copyOfRange(33, 65)))
        return KeyPair(factory.generatePublic(ECPublicKeySpec(point, private.params)), private)
    }

    private val server = MockWebServer().apply { start() }
    private val signIn = LinkSignIn(
        OkHttpClient(), "web-client", "web-secret", "https://example.com/link.html",
        relayUrl = server.url("/relay").toString().trimEnd('/'),
        tokenUrl = server.url("/token").toString(),
    )

    @Test fun laptopPrefixesMatchThePairingPage() {
        fun prefix(ip: String) = DirectLink.addressPrefix(java.net.InetAddress.getByName(ip) as java.net.Inet4Address)
        assertEquals("GT", prefix("10.0.0.202"))
        assertEquals("VN", prefix("192.168.1.57"))
        assertEquals("VFFWC", prefix("172.16.2.1"))
        assertEquals("WKPJZ", prefix("192.168.4.4"))
        assertNull(prefix("8.8.8.8"))
    }

    @Test fun directSignInUsesLocalSocketAndOnlyCallsGoogleForExchange() {
        val address = java.net.InetAddress.getByName("127.0.0.1") as java.net.Inet4Address
        DirectLink(address, signIn, "https://example.com/link", LinkSession(Vector.CODE, vectorKeys())).use { link ->
            val http = OkHttpClient.Builder().followRedirects(false).build()
            fun send(url: String, expected: Int, payload: String? = null): LinkPoll {
                val req = okhttp3.Request.Builder().url(url).apply {
                    if (payload != null) {
                        header("Origin", url.substringBeforeLast("/"))
                        post(payload.toRequestBody())
                    }
                }.build()
                val f = java.util.concurrent.CompletableFuture.supplyAsync { http.newCall(req).execute() }
                val result = link.poll()
                f.get(4, java.util.concurrent.TimeUnit.SECONDS).use {
                    assertEquals(expected, it.code)
                    if (expected == 302) assertEquals(link.qrUrl, it.header("Location"))
                }
                return result
            }
            val root = link.browserAddress.substringBeforeLast("/")
            assertEquals(LinkPoll.Pending, send(link.browserAddress, 302))
            assertEquals(LinkPoll.Pending, send(link.browserAddress.lowercase() + "/", 302))
            assertEquals(LinkPoll.Pending, send("$root/finish", 200))
            assertEquals(LinkPoll.Pending, send("$root/receive/invalid", 400))
            assertEquals(LinkPoll.Pending, send("$root/complete", 400, "invalid"))
            assertEquals(0, server.requestCount)
            server.enqueue(MockResponse().setBody(
                """{"access_token":"at","refresh_token":"rt","expires_in":3599,"id_token":"${idToken("a@example.com")}","scope":"${LinkSignIn.DRIVE_READONLY}"}"""
            ))
            val result = send("$root/complete", 200, LinkCrypto.base64Url(sealed.toByteArray()))
            assertEquals("a@example.com", (result as LinkPoll.Granted).account.email)
            assertEquals(1, server.requestCount)
            val token = server.takeRequest()
            assertEquals("/token", token.path)
            assertTrue(token.body.readUtf8().contains("code_verifier="))
        }
    }

    @After fun stop() = server.shutdown()

    @Test
    fun `the TV reads what the page's WebCrypto sealed`() {
        val keys = vectorKeys()
        assertEquals(Vector.RAW, LinkCrypto.base64Url(LinkCrypto.rawPublicKey(keys)))
        val plain = LinkCrypto.decrypt(
            keys,
            LinkCrypto.fromBase64Url(Vector.EPK)!!,
            LinkCrypto.fromBase64Url(Vector.IV)!!,
            LinkCrypto.fromBase64Url(Vector.CT)!!,
        )
        assertArrayEquals(Vector.PLAIN.toByteArray(), plain)
    }

    @Test
    fun `relay topics match the page's`() {
        assertEquals("megh-66ef9c4823dbb4ebdb63a0ae2a494d9c", LinkSignIn.topic("key", Vector.CODE))
        assertEquals("megh-a16258adedca3660e27a683c2c888582", LinkSignIn.topic("reply", Vector.CODE))
    }

    @Test
    fun `start publishes this TV's key under the code's topic`() {
        server.enqueue(MockResponse().setBody("{}"))
        val session = signIn.start()
        assertEquals(8, session.code.length)
        assertTrue(session.code.all { it in LinkSignIn.ALPHABET })
        val request = server.takeRequest()
        assertEquals("/relay/" + LinkSignIn.topic("key", session.code), request.path)
        assertTrue(request.body.readUtf8().contains(LinkCrypto.base64Url(LinkCrypto.rawPublicKey(session.keys))))
    }

    private fun relayLine(id: String, message: String) =
        """{"id":"$id","event":"message","message":${kotlinx.serialization.json.JsonPrimitive(message)}}"""

    private val sealed = """{"v":1,"epk":"${Vector.EPK}","iv":"${Vector.IV}","ct":"${Vector.CT}"}"""

    private fun idToken(email: String) =
        "e30." + """{"email":"$email"}""".encodeUtf8().base64Url().trimEnd('=') + ".sig"

    @Test
    fun `nothing yet is pending, and junk on the topic is ignored`() {
        val session = LinkSession(Vector.CODE, vectorKeys())
        server.enqueue(MockResponse().setBody(""))
        server.enqueue(MockResponse().setBody(relayLine("a", "not for you") + "\n"))
        assertEquals(LinkPoll.Pending, signIn.poll(session))
        assertEquals(LinkPoll.Pending, signIn.poll(session))
    }

    @Test
    fun `the page's code is exchanged for a whole-Drive account`() {
        val session = LinkSession(Vector.CODE, vectorKeys())
        server.enqueue(MockResponse().setBody(relayLine("m1", sealed) + "\n"))
        server.enqueue(MockResponse().setBody(
            """{"access_token":"at","refresh_token":"rt","expires_in":3599,"id_token":"${idToken("a@example.com")}",""" +
                """"scope":"openid https://www.googleapis.com/auth/userinfo.email ${LinkSignIn.DRIVE_READONLY}"}""",
        ))
        val account = (signIn.poll(session) as LinkPoll.Granted).account
        assertEquals("a@example.com", account.email)
        assertEquals("rt", account.refreshToken)
        assertEquals(AccountRecord.CLIENT_WEB, account.client)

        server.takeRequest() // relay poll
        val exchange = server.takeRequest().body.readUtf8()
        assertTrue(exchange, "code=4%2F0AVGzR1Example-auth-code" in exchange)
        assertTrue(exchange, "client_secret=web-secret" in exchange && "redirect_uri=https%3A%2F%2Fexample.com%2Flink.html" in exchange)
    }

    @Test
    fun `leaving the Drive box unticked is caught`() {
        val session = LinkSession(Vector.CODE, vectorKeys())
        server.enqueue(MockResponse().setBody(relayLine("m1", sealed)))
        server.enqueue(MockResponse().setBody(
            """{"access_token":"at","refresh_token":"rt","id_token":"${idToken("a@example.com")}","scope":"openid email"}""",
        ))
        assertEquals(LinkPoll.NoDriveAccess, signIn.poll(session))
    }

    @Test
    fun `web accounts refresh with the web client and old ones without a secret`() {
        val refresher = TokenRefresher(OkHttpClient(), "android-client", "web-client", "web-secret", server.url("/token").toString())
        repeat(2) { server.enqueue(MockResponse().setBody("""{"access_token":"new"}""")) }
        refresher.refresh("rt", AccountRecord.CLIENT_WEB)
        refresher.refresh("rt")
        val web = server.takeRequest().body.readUtf8()
        val android = server.takeRequest().body.readUtf8()
        assertTrue(web, "client_id=web-client" in web && "client_secret=web-secret" in web)
        assertTrue(android, "client_id=android-client" in android && "client_secret" !in android)
    }

    @Test
    fun `records saved before web sign-in still load as phone accounts`() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val old = """{"email":"a@example.com","refresh_token":"rt","access_token":"at","access_token_expiry_unix":1}"""
        assertEquals(AccountRecord.CLIENT_ANDROID, json.decodeFromString(AccountRecord.serializer(), old).client)
    }
}
