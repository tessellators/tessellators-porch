package io.github.tessellators.tiler

import org.json.JSONException
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.io.InputStream

class UpdateTest {
    private fun newer(installed: String, vararg tags: String) =
        Version.newer(installed, newestIn(tags.joinToString(",", "[", "]") { """{"tag_name":"$it","html_url":"https://example.com"}""" }, installed))?.toString()

    @Test fun ordersBetasAndFinals() {
        val sorted = listOf("0.1.0-beta", "0.1.1-beta", "0.2.0-beta", "0.10.0-beta", "1.0.0-beta", "1.0.0", "1.0.1-beta").map { Version.parse(it)!! }
        assertEquals(sorted, sorted.shuffled().sorted())
        for (t in listOf("1.0", "1.0.0-rc1", "1.0.0/../x", "", "1.0.0-beta.1", "99999999999.0.0")) assertNull(Version.parse(t))
    }

    @Test fun findsTheNewest() {
        assertEquals("0.10.0-beta", newer("0.3.0-beta", "v0.9.0-beta", "nightly", "v0.10.0-beta", "v0.1.1"))
        assertEquals("0.3.0", newer("0.3.0-beta", "v0.3.0", "v0.3.0-beta"))
        assertNull(newer("0.3.0-beta-debug", "v0.3.0-beta", "v0.1.0"))
        assertNull(newer("0.3.0-beta"))
        assertNull(newestIn("""[{"tag_name":"v9.0.0","draft":true}]""", "0.3.0-beta"))
        assertThrows(JSONException::class.java) { newestIn("<html>", "0.3.0-beta") }
        assertEquals("https://github.com/tessellators/tessellators-porch/releases/tag/v0.3.0-beta", releasePage(Version.parse("0.3.0-beta")!!))
    }

    @Test fun offersBetasOnlyToBetas() {
        assertNull(newer("1.0.0", "v1.1.0-beta", "v1.0.0"))
        assertEquals("1.0.1", newer("1.0.0", "v1.1.0-beta", "v1.0.1", "v1.0.0"))
        assertEquals("1.0.0", newer("0.3.2-beta", "v1.0.0", "v0.3.2-beta"))
        assertEquals("1.1.0", newer("1.1.0-beta", "v1.1.0", "v1.1.0-beta"))
        assertEquals("1.2.0-beta", newer("1.1.0-beta", "v1.2.0-beta", "v1.1.0"))
        // One that an earlier version of the app found and saved.
        assertNull(Version.newer("1.0.0", Version.parse("1.1.0-beta")))
        assertEquals("1.0.1", Version.newer("1.0.0", Version.parse("1.0.1"))?.toString())
    }

    @Test fun checksOnceADay() {
        val day = 24 * 60 * 60 * 1000L
        assertTrue(updateCheckDue(0, 10 * day))
        assertFalse(updateCheckDue(day, 2 * day - 1)); assertTrue(updateCheckDue(day, 2 * day))
        assertTrue("The clock was set back", updateCheckDue(day, day - 1))
    }

    @Test fun stopsAnAnswerWithoutEnd() {
        val text = "é".repeat(20_000)
        assertEquals(text, text.byteInputStream().readText(40_000))
        var served = 0L
        val endless = object : InputStream() {
            override fun read(): Int = 'x'.code
            override fun read(b: ByteArray, off: Int, len: Int): Int = len.also { served += it }
        }
        assertThrows(IOException::class.java) { endless.readText(1024 * 1024) }
        assertTrue("read $served", served <= 1024 * 1024 + 16 * 1024)
    }

    /** A redirect is an answer that isn't one: it is neither followed nor read. */
    @Test fun refusesRedirects() {
        java.net.ServerSocket(0).use { server ->
            val seen = java.util.concurrent.atomic.AtomicInteger()
            kotlin.concurrent.thread(isDaemon = true) {
                runCatching {
                    while (true) server.accept().use { s ->
                        seen.incrementAndGet()
                        val input = s.getInputStream().bufferedReader(); while (!input.readLine().isNullOrEmpty()) Unit
                        s.getOutputStream().write("HTTP/1.1 302 Found\r\nLocation: http://127.0.0.1:${server.localPort}/b\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    }
                }
            }
            assertThrows(IOException::class.java) { kotlinx.coroutines.runBlocking { newestRelease("0.3.0-beta", "http://127.0.0.1:${server.localPort}/a") } }
            assertEquals(1, seen.get())
        }
    }
}
