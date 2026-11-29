package dev.megh.core.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingLinkTest {

    private val fp = (1..32).joinToString(":") { "%02X".format(it) }
    private val fpCompact = fp.replace(":", "")

    @Test
    fun `round trips IPv4 and IPv6`() {
        val v4 = PairingLink("10.0.0.202", 35359, fp, "600190")
        assertEquals(v4, PairingLink.parse(v4.encode()))
        val v6 = PairingLink("[fd12:3456::5]", 443, fp, "000123")
        assertEquals(v6, PairingLink.parse(v6.encode()))
    }

    @Test
    fun `the QR text stays short`() {
        val link = PairingLink("192.168.100.200", 65535, fp, "600190").encode()
        assertTrue(link, link.length < 125)
    }

    @Test
    fun `accepts lowercase fingerprints and normalizes them`() {
        val parsed = PairingLink.parse("megh://pair?host=192.168.1.5&port=80&fp=${fpCompact.lowercase()}&code=123456")
        assertEquals(fp, parsed?.fingerprint)
    }

    @Test
    fun `public hosts never parse, so a web link can't aim tokens at the internet`() {
        listOf("8.8.8.8", "172.32.0.1", "100.86.222.20", "evil.example", "[2001:db8::5]", "127.0.0.1", "[::1]", "10.0.0.300")
            .forEach { host ->
                assertNull(host, PairingLink.parse("megh://pair?host=$host&port=80&fp=$fpCompact&code=123456"))
            }
    }

    @Test
    fun `malformed links do not parse`() {
        listOf(
            "",
            "not a link",
            "https://pair?host=10.0.0.1&port=80&fp=$fpCompact&code=123456",
            "megh://other?host=10.0.0.1&port=80&fp=$fpCompact&code=123456",
            "megh://pair?port=80&fp=$fpCompact&code=123456",
            "megh://pair?host=10.0.0.1&port=0&fp=$fpCompact&code=123456",
            "megh://pair?host=10.0.0.1&port=99999&fp=$fpCompact&code=123456",
            "megh://pair?host=10.0.0.1&port=80&fp=ABCD&code=123456",
            "megh://pair?host=10.0.0.1&port=80&fp=$fpCompact&code=12345",
            "megh://pair?host=10.0.0.1&port=80&fp=$fpCompact",
        ).forEach { assertNull(it, PairingLink.parse(it)) }
    }

    @Test
    fun `private ranges`() {
        listOf("10.1.2.3", "172.16.0.1", "172.31.255.1", "192.168.1.1", "169.254.1.1", "[fc00::1]", "[fd00:1::2]")
            .forEach { assertTrue(it, PairingLink.isPrivateHost(it)) }
        assertFalse(PairingLink.isPrivateHost("[fe80::1]"))
    }
}
