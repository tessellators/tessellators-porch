package app.porch

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.webkit.CookieManager
import com.caverock.androidsvg.SVG
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URL
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** True if something accepts connections at this address. */
suspend fun answers(url: String, timeoutMs: Int = 3000): Boolean = withContext(Dispatchers.IO) {
    runCatching { Socket().use { it.connect(InetSocketAddress(hostOf(url), portOf(url)), timeoutMs) } }.isSuccess
}

/** [url] itself if it may be opened as it is, otherwise its HTTPS form. */
suspend fun safeUrl(url: String): String = withContext(Dispatchers.IO) { safeUrlNow(url) }

private fun safeUrlNow(url: String) = if (!isPlainHttp(url) || plainHttpAllowed(url, ::lookUp)) url else toHttps(url)

/** The addresses behind a name. Not on the main thread. */
fun lookUp(host: String): List<String> = InetAddress.getAllByName(host).mapNotNull { it.hostAddress?.substringBefore('%') }

fun fingerprint(cert: X509Certificate): String =
    MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString(":") { "%02X".format(it) }

class SiteInfo(val title: String?, val icon: Bitmap?)

/** Reads a site's own title and best icon, the way a browser's "add to home screen" would. */
class SiteReader(private val store: Store) {
    private class Page(val url: String, val bytes: ByteArray, val type: String, val path: SitePath)

    suspend fun read(url: String): SiteInfo = withContext(Dispatchers.IO) {
        val page = runCatching { safeUrlNow(url).let { get(it, SitePath(originOf(it), ::lookUp)) } }.getOrNull()
        val html = page?.takeIf { "html" in it.type }?.let { String(it.bytes) }.orEmpty()
        val base = page?.url ?: url
        // What a page or its manifest names is fetched as the next step on that file's own way.
        fun fetch(at: String, named: Page) = get(at, named.path.copy(cookiesFor = originOf(base)))
        val fromManifest = mutableMapOf<IconLink, Page>()
        val links = iconLinks(html).toMutableList()
        manifestLink(html)?.let { href ->
            runCatching { fetch(resolve(base, href), page!!) }.getOrNull()?.let { m ->
                manifestIcons(String(m.bytes)).map { it.copy(href = resolve(m.url, it.href)) }.forEach { links += it; fromManifest[it] = m }
            }
        }
        val fallbacks = listOf("/apple-touch-icon.png", "/favicon.svg", "/favicon.ico").map { IconLink(it, 0) }
        var best: Bitmap? = null
        if (page != null) for (link in links.sortedByDescending { it.size }.take(MAX_ICONS) + fallbacks) {
            val bmp = runCatching { decode(fetch(resolve(base, link.href), fromManifest[link] ?: page)) }.getOrNull() ?: continue
            if (best == null || bmp.width > best.width) best = bmp
            if (best.width >= 96) break
        }
        SiteInfo(titleOf(html), best)
    }

    private fun resolve(base: String, href: String) = URI(base).resolve(href.replace(" ", "%20")).toString()

    private fun decode(page: Page): Bitmap? {
        val head = String(page.bytes, 0, minOf(page.bytes.size, 600))
        if ("svg" in page.type || "<svg" in head) {
            val svg = SVG.getFromString(String(page.bytes))
            if (svg.documentViewBox == null && svg.documentWidth > 0) svg.setDocumentViewBox(0f, 0f, svg.documentWidth, svg.documentHeight)
            svg.setDocumentWidth("100%"); svg.setDocumentHeight("100%")
            return Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
                .also { svg.renderToCanvas(Canvas(it), RectF(0f, 0f, 192f, 192f)) }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(page.bytes, 0, page.bytes.size, bounds)
        if (bounds.outWidth !in 1..4096 || bounds.outHeight !in 1..4096) return null
        val raw = BitmapFactory.decodeByteArray(page.bytes, 0, page.bytes.size) ?: return null
        val scale = 192f / maxOf(raw.width, raw.height)
        return if (scale >= 1f) raw
        else Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt().coerceAtLeast(1), (raw.height * scale).toInt().coerceAtLeast(1), true)
    }

    private fun get(start: String, from: SitePath): Page {
        var url = start
        var path = from
        repeat(6) {
            url = safeUrlNow(url)
            require(url.startsWith("http"))
            path = path.to(url) ?: error("A public page may not reach into the home network")
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                if (c is HttpsURLConnection) pin(c, url)
                c.connectTimeout = 4000; c.readTimeout = 6000
                c.instanceFollowRedirects = false
                if (originOf(url) == path.cookiesFor) CookieManager.getInstance().getCookie(url)?.let { c.setRequestProperty("Cookie", it) }
                c.setRequestProperty("Accept", "text/html,image/*,*/*")
                val code = c.responseCode
                if (code in 300..399) {
                    url = resolve(url, c.getHeaderField("Location"))
                    return@repeat
                }
                check(code == 200) { "HTTP $code" }
                val bytes = c.inputStream.use { it.readNBytes(3_000_000) }
                return Page(url, bytes, c.contentType.orEmpty().lowercase(), path)
            } finally { c.disconnect() }
        }
        error("Too many redirects")
    }

    /** Accepts normally valid certificates, plus the exact one the user approved for this host. */
    @SuppressLint("CustomX509TrustManager", "BadHostnameVerifier")
    private fun pin(c: HttpsURLConnection, url: String) {
        val trusted = store.trustedCert("${hostOf(url)}:${portOf(url)}") ?: return
        val system = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(null as KeyStore?) }.trustManagers.filterIsInstance<X509TrustManager>().first()
        val tm = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, type: String) = throw CertificateException()
            override fun checkServerTrusted(chain: Array<X509Certificate>, type: String) {
                if (fingerprint(chain[0]) != trusted) system.checkServerTrusted(chain, type)
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers
        }
        c.sslSocketFactory = SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), null) }.socketFactory
        val normal = HttpsURLConnection.getDefaultHostnameVerifier()
        c.setHostnameVerifier { h, s ->
            fingerprint(s.peerCertificates[0] as X509Certificate) == trusted || normal.verify(h, s)
        }
    }
}

/** A page can name any number of icons. The largest few are enough. */
private const val MAX_ICONS = 8

/**
 * The way a request takes from address to address. Once it has been outside the home network it can't get back in,
 * so that no public page can use the app to reach devices at home. Only [cookiesFor] gets cookies.
 */
data class SitePath(val cookiesFor: String?, val lookUp: (String) -> List<String>, val public: Boolean = false) {
    /** The way with one more step, or null if that step is not allowed. */
    fun to(url: String): SitePath? {
        val host = hostOf(url) ?: return null
        if (isLocalHost(host)) return if (public) null else this
        val found = lookUp(host)
        // 0.0.0.0 and :: are the phone itself.
        if (public && found.any { isLocalHost(it) || it.startsWith("0.") || it == "::" }) return null
        return if (found.isNotEmpty() && found.all(::isLocalHost)) this else copy(public = true)
    }
}

data class IconLink(val href: String, val size: Int)

private val linkTag = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
private fun attr(tag: String, name: String): String? =
    Regex("\\b$name\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))", RegexOption.IGNORE_CASE).find(tag)
        ?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.replace("&amp;", "&")

private fun sizeOf(text: String?) = text?.split(' ')?.mapNotNull { it.lowercase().substringBefore('x').toIntOrNull() }?.maxOrNull()

fun iconLinks(html: String): List<IconLink> = linkTag.findAll(html).mapNotNull { m ->
    val rel = attr(m.value, "rel")?.lowercase()?.split(' ') ?: return@mapNotNull null
    val href = attr(m.value, "href") ?: return@mapNotNull null
    if (href.startsWith("data:")) return@mapNotNull null
    when {
        "apple-touch-icon" in rel || "apple-touch-icon-precomposed" in rel -> IconLink(href, sizeOf(attr(m.value, "sizes")) ?: 180)
        "icon" in rel -> IconLink(href, sizeOf(attr(m.value, "sizes")) ?: if (href.substringBefore('?').endsWith(".svg")) 170 else 32)
        else -> null
    }
}.toList()

fun manifestLink(html: String): String? =
    linkTag.findAll(html).firstOrNull { attr(it.value, "rel").equals("manifest", true) }?.let { attr(it.value, "href") }

fun manifestIcons(json: String): List<IconLink> = runCatching {
    val icons = JSONObject(json).getJSONArray("icons")
    (0 until icons.length()).map { icons.getJSONObject(it) }
        .filter { it.optString("purpose", "any").contains("any") }
        .map { IconLink(it.getString("src"), sizeOf(it.optString("sizes")) ?: 100) }
}.getOrDefault(emptyList())

fun titleOf(html: String): String? =
    Regex("<title[^>]*>([^<]*)</title>", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)?.trim()
        ?.replace("&amp;", "&")?.replace("&#39;", "'")?.takeIf { it.isNotEmpty() }

/** The colour that gives an icon its character, and whether it would vanish on a dark or a light tile. */
class IconLook(val color: Int, val dark: Boolean, val light: Boolean)

fun lookOf(icon: Bitmap): IconLook {
    val small = Bitmap.createScaledBitmap(icon.copy(Bitmap.Config.ARGB_8888, false), 24, 24, true)
    val px = IntArray(576).also { small.getPixels(it, 0, 24, 0, 0, 24, 24) }
    val hsv = FloatArray(3)
    var r = 0f; var g = 0f; var b = 0f; var w = 0f; var light = 0f; var solid = 0
    for (p in px) {
        if (Color.alpha(p) < 128) continue
        solid++
        light += Color.luminance(p)
        Color.colorToHSV(p, hsv)
        val k = hsv[1] * hsv[2] + 0.001f
        r += Color.red(p) * k; g += Color.green(p) * k; b += Color.blue(p) * k; w += k
    }
    if (solid == 0) return IconLook(Color.GRAY, dark = false, light = false)
    // A black or grey icon still has to look lit, so dark colours are lifted.
    Color.RGBToHSV((r / w).toInt(), (g / w).toInt(), (b / w).toInt(), hsv)
    hsv[2] = hsv[2].coerceAtLeast(0.7f)
    val seeThrough = solid < 520
    return IconLook(Color.HSVToColor(hsv), dark = seeThrough && light / solid < 0.1f, light = seeThrough && light / solid > 0.75f)
}
