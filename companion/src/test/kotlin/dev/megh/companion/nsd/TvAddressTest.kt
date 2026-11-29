package dev.megh.companion.nsd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.InetAddress

class TvAddressTest {

    private fun ip(literal: String): InetAddress = InetAddress.getByName(literal)

    @Test
    fun `prefers IPv4 over any IPv6`() {
        val picked = TvAddress.pick(listOf(ip("2001:db8::5"), ip("fe80::1"), ip("192.168.1.20")))
        assertEquals(ip("192.168.1.20"), picked)
    }

    @Test
    fun `falls back to routable IPv6`() {
        assertEquals(ip("2001:db8::5"), TvAddress.pick(listOf(ip("fe80::1"), ip("2001:db8::5"))))
    }

    @Test
    fun `link-local only is not usable`() {
        assertNull(TvAddress.pick(listOf(ip("fe80::1"))))
        assertNull(TvAddress.pick(emptyList()))
    }

    @Test
    fun `manual entry accepts IPv4 and bracketed IPv6 with a port`() {
        val v4 = TvAddress.parseManual(" 10.0.0.202:35608 ")!!
        assertEquals("10.0.0.202", v4.urlHost)
        assertEquals(35608, v4.port)
        val v6 = TvAddress.parseManual("[2001:db8::5]:443")!!
        assertEquals("[2001:db8:0:0:0:0:0:5]", v6.urlHost)
        assertEquals(443, v6.port)
    }

    @Test
    fun `manual entry rejects malformed input`() {
        listOf(
            "", "10.0.0.202", "10.0.0.300:80", "10.0.0.202:0", "10.0.0.202:70000",
            "tv.local:443", "[fe80::1]:443", "[nonsense]:443", "2001:db8::5:443",
        ).forEach { assertNull(it, TvAddress.parseManual(it)) }
    }

    @Test
    fun `IPv6 goes in brackets, IPv4 does not`() {
        assertEquals("192.168.1.20", TvAddress.urlHost(ip("192.168.1.20")))
        assertEquals("[2001:db8:0:0:0:0:0:5]", TvAddress.urlHost(ip("2001:db8::5")))
    }
}
