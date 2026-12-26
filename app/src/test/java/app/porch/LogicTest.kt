package app.porch

import org.junit.Assert.*
import org.junit.Test

class LogicTest {
    @Test fun localHosts() {
        listOf("192.168.0.20", "10.0.0.4", "172.16.1.1", "172.31.0.9", "100.80.1.2", "127.0.0.1", "homeassistant", "nas.local",
            "pi.lan", "fritz.box", "nas.fritz.box", "x.home.arpa", "box.tail1.ts.net", "fe80::1", "fd12::3", "[fd12::3]")
            .forEach { assertTrue(it, isLocalHost(it)) }
        listOf("google.com", "172.32.0.1", "8.8.8.8", "100.128.0.1", "192.169.1.1", "local.example.com", "10.0.0.4.evil.com", "2001:4860::8888")
            .forEach { assertFalse(it, isLocalHost(it)) }
    }

    @Test fun addresses() {
        assertEquals("http://192.168.1.5:8123", normalizeUrl(" 192.168.1.5:8123 "))
        assertEquals("http://nas:5000/a?b=c d".replace(" ", ""), normalizeUrl("nas:5000/a?b=cd"))
        assertEquals("https://ha.example.com", normalizeUrl("ha.example.com"))
        assertEquals("https://10.0.0.2:8006", normalizeUrl("https://10.0.0.2:8006"))
        listOf("", "a b", "ftp://x", "http://", "javascript:alert(1)").forEach { assertNull(it, normalizeUrl(it)) }
        assertEquals(8006, portOf("https://10.0.0.2:8006/x")); assertEquals(443, portOf("https://a.b")); assertEquals(80, portOf("http://a.b"))
        assertEquals("ha", hostOf("http://user:pw@HA:1/#/x|y"))
        assertEquals("ha.local", hostOf("http://ha.local/d?x={a}|b"))
    }

    @Test fun signInsLeaveTheAddress() {
        assertEquals("http://192.168.0.20:8123/a@b", normalizeUrl("http://sam:example@192.168.0.20:8123/a@b"))
        assertEquals("http://nas/x", normalizeUrl("sam:example@nas/x"))
        assertEquals("https://a.example.com/?q=x@y", normalizeUrl("https://a.example.com/?q=x@y"))
        assertEquals("https://a.example.com", normalizeUrl("https://a.example.com"))
    }

    @Test fun localAccess() {
        listOf("http://192.168.0.20:8123", "http://nas", "https://127.example.lan").forEach { assertTrue(it, needsLocalAccess(it)) }
        listOf("http://127.0.0.1:8080", "http://localhost:3000", "http://[::1]", "https://www.example.com").forEach { assertFalse(it, needsLocalAccess(it)) }
    }

    @Test fun shortNames() {
        assertEquals(".20:8123", shortHost("http://192.168.0.20:8123"))
        assertEquals("nas:5000", shortHost("http://nas.local:5000/x"))
        assertEquals("grafana.example.com", shortHost("https://grafana.example.com"))
    }

    @Test fun iconsFromHtml() {
        val html = """<head><title>Home Assistant</title><link rel="manifest" href="/manifest.json" crossorigin>
            <link rel=icon href=/static/icons/favicon.ico><link rel='apple-touch-icon' sizes="180x180" href='/a.png?x=1&amp;y=2'>
            <link rel="mask-icon" href="/m.svg"><link rel="stylesheet" href="/s.css"></head>"""
        assertEquals(listOf(IconLink("/static/icons/favicon.ico", 32), IconLink("/a.png?x=1&y=2", 180)), iconLinks(html))
        assertEquals("/manifest.json", manifestLink(html))
        assertEquals("Home Assistant", titleOf(html))
        assertEquals(listOf(IconLink("i.png", 512)), manifestIcons("""{"icons":[{"src":"i.png","sizes":"512x512"},{"src":"m.png","sizes":"512x512","purpose":"maskable"}]}"""))
    }

    @Test fun pinDelays() {
        assertEquals(listOf(30_000L, 60_000L, 120_000L, 900_000L), listOf(5, 6, 7, 40).map(::pinDelay))
    }

    @Test fun plainHttpOnlyAtHome() {
        val names = mapOf("home.example.com" to listOf("192.168.0.4", "fd00::4"), "www.example.com" to listOf("203.0.113.9"), "mixed.example.com" to listOf("10.0.0.1", "203.0.113.9"))
        fun allowed(url: String) = plainHttpAllowed(url) { names[it] ?: throw java.net.UnknownHostException(it) }
        assertTrue(allowed("http://192.168.0.4:3000"))
        assertTrue(allowed("http://home.example.com/x"))
        assertFalse(allowed("http://www.example.com"))
        assertFalse(allowed("http://mixed.example.com"))
        assertFalse(allowed("http://unknown.example.com"))
    }

    @Test fun httpsUpgrade() {
        assertEquals("https://a.example.com/x?y", toHttps("http://a.example.com/x?y"))
        assertEquals("https://a.example.com:8080", toHttps("HTTP://a.example.com:8080"))
        assertEquals("https://a.example.com", toHttps("https://a.example.com"))
        assertEquals("192.168.0.20:8123", hostAndPort("http://192.168.0.20:8123/lovelace"))
        assertEquals("grafana.example.com", hostAndPort("https://grafana.example.com/d/1"))
    }

    @Test fun lockTimer() {
        assertTrue(locksAfter(0, 0))
        assertFalse(locksAfter(59_999, 1))
        assertTrue(locksAfter(60_000, 1))
        assertTrue(locksAfter(3_600_000, 60))
        assertTrue(locksAfter(-1, 60))
    }

    @Test fun desktopAgents() {
        val phone = "Mozilla/5.0 (Linux; Android 16; Pixel 10 Build/X; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/143.0.0.0 Mobile Safari/537.36"
        val desktop = desktopAgent(phone)
        assertTrue(desktop, "Chrome/143.0.0.0" in desktop && "X11; Linux x86_64" in desktop)
        listOf("Mobile", "Android", "wv", "Version/4.0").forEach { assertFalse(it, it in desktop) }
    }
}
