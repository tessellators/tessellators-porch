package io.github.tessellators.tiler

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** By number, not by name, so that installed apps still find it if the repository is ever renamed. */
const val RELEASES = "https://api.github.com/repositories/1512360535/releases?per_page=20"
/** Twenty releases are about 50 KB. */
private const val MAX_ANSWER = 1024 * 1024
private const val DAY_MS = 24 * 60 * 60 * 1000L

/** Whether the last check is a day old. A date that lies ahead means that the phone's clock was set back. */
fun updateCheckDue(last: Long, now: Long) = now - last !in 0..<DAY_MS

/** Built from a parsed version, never from an address in the answer. */
fun releasePage(version: Version) = "$PROJECT/releases/tag/v$version"

/** One anonymous request for the list of releases. It includes betas, unlike "releases/latest". */
suspend fun newestRelease(installed: String, address: String = RELEASES): Version? = withContext(Dispatchers.IO) {
    val c = URL(address).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 10_000; c.readTimeout = 10_000
        c.instanceFollowRedirects = false
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "tessellators-tiler")
        if (c.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${c.responseCode}")
        newestIn(c.inputStream.use { it.readText(MAX_ANSWER) }, installed)
    } finally { c.disconnect() }
}

/** The newest release for the [installed] version. Takes nothing but the version numbers from the answer. */
fun newestIn(answer: String, installed: String): Version? = JSONArray(answer).let { all ->
    (0 until all.length()).map(all::getJSONObject).filterNot { it.optBoolean("draft") }.mapNotNull { Version.parse(it.optString("tag_name")) }
        .filter { Version.suits(installed, it) }.maxOrNull()
}

/** Everything as text, or an error as soon as there is more than [limit] bytes. */
fun InputStream.readText(limit: Int): String {
    val all = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val n = read(buffer)
        if (n < 0) return all.toString("UTF-8")
        if (all.size() + n > limit) throw IOException("Answer too large")
        all.write(buffer, 0, n)
    }
}

/** MAJOR.MINOR.PATCH, optionally "-beta". A beta sorts before the final release of the same number. */
data class Version(val major: Int, val minor: Int, val patch: Int, val beta: Boolean) : Comparable<Version> {
    override fun compareTo(other: Version) = compareValuesBy(this, other, Version::major, Version::minor, Version::patch, { !it.beta })

    override fun toString() = "$major.$minor.$patch" + if (beta) "-beta" else ""

    companion object {
        private val FORMAT = Regex("""v?(\d{1,6})\.(\d{1,6})\.(\d{1,6})(-beta)?""")

        fun parse(text: String): Version? = FORMAT.matchEntire(text)?.destructured?.let { (a, b, c, beta) ->
            Version(a.toInt(), b.toInt(), c.toInt(), beta.isNotEmpty())
        }

        private fun current(installed: String) = parse(installed.removeSuffix("-debug"))

        /** Betas are only for those who have one. */
        fun suits(installed: String, found: Version) = !found.beta || current(installed)?.beta == true

        /** [found] if it is newer than the [installed] app and suits it. */
        fun newer(installed: String, found: Version?): Version? {
            val current = current(installed) ?: return null
            return found?.takeIf { it > current && suits(installed, it) }
        }
    }
}
