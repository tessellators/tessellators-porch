package io.github.tessellators.tiler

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

    /** From the list that Player uses, plus the forms that browsers read as another address. */
    @Test fun localHostsStrictly() {
        listOf("10.0.0.1", "10.255.255.255", "172.16.0.1", "172.31.255.254", "169.254.1.1", "100.64.0.1", "100.127.255.254",
            "::1", "fc00::1", "fd12:3456:789a::1", "fe80::1", "febf::1", "HomeAssistant.LOCAL", "music.home.arpa", "music.internal",
            "music.example-tailnet.ts.net", "nas", "nas1", "pi-4", "0x-nas")
            .forEach { assertTrue(it, isLocalHost(it)) }
        listOf("9.255.255.255", "11.0.0.1", "126.0.0.1", "128.0.0.1", "172.15.255.255", "192.167.0.1", "169.253.0.1", "169.255.0.1", "100.63.255.255",
            "010.0.0.1", "010.8.8.8", "10.0.0.01", "134744072", "167772161", "0x8080808", "0xa.0.0.1", "0x", "10.1", "10.0.0.1.1", "256.1.1.1", "+10.0.0.1", "0.0.0.0",
            "::", "::ffff:8.8.8.8", "::ffff:192.168.0.1", "fc::1", "fd::1", "fe8::1", "fec0::1", "fe70::1", "fcxx::1", "",
            "homeassistant.local.example.com", "homeassistant-local.example", "evil.ts.net.example.com", "examplets.net", "192.168.0.1.example.com", "fd00.example.com")
            .forEach { assertFalse(it, isLocalHost(it)) }
        listOf("http://134744072", "http://010.8.8.8", "http://192.168.0.1@example.com").forEach { assertFalse(it, plainHttpAllowed(it) { emptyList() }) }
    }

    @Test fun origins() {
        assertEquals("http://nas:80", originOf("http://NAS/x?y#z"))
        assertEquals("https://nas:443", originOf("https://nas"))
        assertEquals("http://[fd12::3]:8123", originOf("http://[fd12::3]:8123/a"))
        listOf("", "about:blank", "blob:https://nas/1", "mailto:a@b.example").forEach { assertNull(it, originOf(it)) }
    }

    @Test fun findsWhoAsksForASignIn() {
        val a = Askers()
        assertNull(a.whoAsks("nas"))
        a.opens("http://nas:8080/")
        assertEquals("http://nas:8080", a.whoAsks("NAS"))
        assertEquals("http://nas:8080", a.page)
        a.shows()
        a.requests("http://nas:8080/style.css"); a.requests("http://pi:3000/panel")
        assertEquals("http://nas:8080", a.whoAsks("nas"))
        assertEquals("http://pi:3000", a.whoAsks("pi"))
        // Another service on the same machine, or the same one without encryption: nobody can tell.
        a.requests("http://nas:9999/")
        assertNull(a.whoAsks("nas"))
        // The page before can still ask until the new one is there.
        a.opens("https://nas:8443/"); assertNull(a.whoAsks("nas"))
        a.opens("https://nas:8443/two"); assertNull(a.whoAsks("nas"))
        a.shows(); assertNull(a.whoAsks("nas"))
        a.opens("https://nas:8443/three"); assertEquals("https://nas:8443", a.whoAsks("nas"))
    }

    @Test fun signInKeys() {
        val key = authKey("http://nas:8080", "Private|area")
        assertFalse(isOldAuthKey(key))
        assertTrue(isOldAuthKey("auth|nas|Private area")); assertTrue(isOldAuthKey("auth|nas|http://x:1|y"))
        assertFalse(isOldAuthKey("http://nas:8123"))
        assertTrue(isKeyOf(key, "nas")); assertTrue(isKeyOf("https://nas:8123", "nas")); assertTrue(isKeyOf("https://nas", "nas"))
        assertFalse(isKeyOf(key, "pi")); assertFalse(isKeyOf("https://nas.example.com", "nas"))
        assertTrue(isKeyOf(authKey("http://[fd12::3]:80", "x"), "fd12::3"))
    }

    @Test fun publicPagesStayOutOfTheHomeNetwork() {
        val names = mapOf("www.example.com" to listOf("203.0.113.9"), "trap.example.com" to listOf("203.0.113.9", "192.168.0.4"),
            "home.example.com" to listOf("192.168.0.4"), "zero.example.com" to listOf("0.0.0.0"))
        val start = SitePath("https://www.example.com:443", { names[it] ?: throw java.net.UnknownHostException(it) })
        val outside = start.to("https://www.example.com/")!!
        listOf("http://192.168.0.1/icon.png", "https://nas/icon.png", "https://home.example.com/i", "https://trap.example.com/i", "https://zero.example.com/i", "https://127.0.0.1/")
            .forEach { assertNull(it, outside.to(it)) }
        assertNotNull(outside.to("https://www.example.com/i.png"))
        // From home, everything is open, until the way leads outside.
        val home = start.to("https://home.example.com/")!!.to("http://192.168.0.1/")!!
        assertNull(home.to("https://www.example.com/")!!.to("http://192.168.0.1/"))
        assertNull(start.to("https://trap.example.com/")!!.to("http://192.168.0.1/"))
    }

    @Test fun leadsHomeByNameOrAddress() {
        val names = mapOf("home.example.com" to listOf("192.168.0.4"), "www.example.com" to listOf("203.0.113.9"), "mixed.example.com" to listOf("192.168.0.4", "203.0.113.9"))
        val find = { h: String -> names[h] ?: throw java.net.UnknownHostException(h) }
        listOf("http://192.168.0.4/a.zip", "https://nas:5001/a.zip", "https://home.example.com/a.zip").forEach { assertTrue(it, leadsHome(it, find)) }
        listOf("https://www.example.com/a.zip", "https://mixed.example.com/a.zip", "https://gone.example.com/a.zip").forEach { assertFalse(it, leadsHome(it, find)) }
    }

    @Test fun copiesUntilTheEndOrTheStop() {
        val out = java.io.ByteArrayOutputStream()
        copy(ByteArray(200_000) { 7 }.inputStream(), out) {}
        assertEquals(200_000, out.size())
        var steps = 0
        assertThrows(IllegalStateException::class.java) { copy(object : java.io.InputStream() { override fun read() = 1 }, out) { check(++steps < 10) } }
    }

    @Test fun nothingGoesUnencryptedOutside() {
        val found = { h: String -> if (h == "home.example.com") listOf("10.0.0.1") else listOf("203.0.113.9") }
        assertTrue(goesInTheOpen("http://www.example.com/login", found))
        assertTrue(goesInTheOpen("HTTP://www.example.com/", found))
        assertFalse(goesInTheOpen("https://www.example.com/login", found))
        assertFalse(goesInTheOpen("http://192.168.0.4/login", found))
        assertFalse(goesInTheOpen("http://home.example.com/login", found))
    }

    @Test fun certificates() {
        assertEquals(CertStep.Ask, certStep("proxmox.lan", "AA", null, false))
        assertEquals(CertStep.Accept, certStep("proxmox.lan", "AA", "AA", false))
        assertEquals(CertStep.AskChanged, certStep("192.168.0.4", "AA", "BB", false))
        assertEquals(CertStep.Warn, certStep("ha.example.com", "AA", null, false))
        assertEquals(CertStep.Warn, certStep("ha.example.com", "AA", "BB", false))
        assertEquals(CertStep.Accept, certStep("ha.example.com", "AA", "AA", false))
        listOf("ha.example.com", "nas.lan").forEach { assertEquals(CertStep.Refuse, certStep(it, "AA", "AA", true)) }
    }

    @Test fun fillsOnlyWhereTheUserWent() {
        assertTrue(fillsUnasked("http://nas:8123", "http://nas:8123/lovelace"))
        assertTrue(fillsUnasked("http://nas", "http://NAS:80/x"))
        assertTrue(fillsUnasked("https://auth.example.com", "http://nas:8123"))
        listOf("http://nas:5000", "http://nas", "http://pi:8123", "http://192.168.0.4", "null", "").forEach { assertFalse(it, fillsUnasked(it, "http://nas:8123")) }
        assertFalse("Not the encrypted address either", fillsUnasked("http://nas:443", "https://nas"))
    }

    @Test fun whoMayTalkToTheApp() {
        assertEquals(setOf("http://192.168.0.4:8123", "http://192.168.0.4", "https://192.168.0.4", "https://pi:443"), mayTalk("http://192.168.0.4:8123/x", listOf("https://pi/y")))
        assertEquals(setOf("http://[fd12::3]:80", "http://[fd12::3]", "https://[fd12::3]"), mayTalk("http://[fd12::3]", emptyList()))
        assertEquals(setOf("https://ha.example.com:443", "http://ha.example.com", "https://ha.example.com", "https://*.ha.example.com"), mayTalk("https://ha.example.com", emptyList()))
        // Never the names next to it, which can belong to someone else.
        for (host in listOf("name.duckdns.org", "example.co.uk"))
            assertEquals(setOf("https://$host:443", "http://$host", "https://$host", "https://*.$host"), mayTalk("https://$host", emptyList()))
        assertEquals(setOf("http://nas.lan:5000", "http://nas.lan", "https://nas.lan", "http://*.nas.lan", "https://*.nas.lan"), mayTalk("http://nas.lan:5000", emptyList()))
        assertEquals(3, mayTalk("http://nas:5000", emptyList()).size)
    }

    @Test fun sameAddress() {
        assertTrue(sameOrigin("http://nas/file.zip", "http://NAS:80/list"))
        listOf("https://nas/file.zip", "http://nas:81/file.zip", "http://files.nas/x", "").forEach { assertFalse(it, sameOrigin(it, "http://nas/list")) }
        assertFalse(sameOrigin("", ""))
    }

    @Test fun appLinks() {
        listOf("mailto", "TEL", "geo").forEach { assertTrue(it, opensInApp(it)) }
        listOf(null, "intent", "file", "content", "android-app", "javascript", "someapp").forEach { assertFalse("$it", opensInApp(it)) }
    }

    @Test fun cookiesOfADeletedPage() {
        assertEquals("a=; Max-Age=0; Path=/x; Secure", expired("a=1; path=/x; secure; httponly", emptyList()))
        assertEquals("a=; Max-Age=0; Path=/; Domain=example.com", expired("a=1; domain=.example.com; path=/", listOf("nas")))
        assertNull(expired("a=1; domain=.example.com; path=/", listOf("grafana.example.com")))
        assertTrue(mayShareSite("a.example.com", "b.example.com"))
        listOf("nas.local" to "pi.local", "192.168.0.1" to "192.168.0.2", "nas" to "pi").forEach { (a, b) -> assertFalse(mayShareSite(a, b)) }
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

    /** Each of these took minutes with a search that starts over at every tag. */
    @Test(timeout = 5000) fun brokenPagesTakeNoTime() {
        listOf("<link ", "<title ", "<title>", "<link rel=", "<link rel=\"", "<link rel=icon href=a>").forEach { part ->
            val html = part.repeat(3_000_000 / part.length)
            assertTrue(iconLinks(html).size <= 200)
            manifestLink(html)
            assertNull(titleOf(html)?.takeIf { it.isNotEmpty() })
        }
    }

    @Test fun titles() {
        assertEquals("A & B", titleOf("<html><TITLE lang=en> A &amp; B </TITLE>"))
        assertNull(titleOf("<titlebar>x</titlebar>")); assertNull(titleOf("<title></title>")); assertNull(titleOf("<title>x"))
    }

    @Test fun readsOnlySoMuch() {
        val endless = object : java.io.InputStream() {
            override fun read() = 1
            override fun read(b: ByteArray, off: Int, len: Int) = 1
        }
        assertEquals(1000, readSome(endless, 1000) {}.size)
        var steps = 0
        assertThrows(IllegalStateException::class.java) { readSome(endless, 1000) { check(++steps < 10) } }
        assertEquals(3, readSome(byteArrayOf(1, 2, 3).inputStream(), 1000) {}.size)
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
