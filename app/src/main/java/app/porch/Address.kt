package app.porch

import java.net.URI

/** What the user typed, as a full address, or null if it can't be one. */
fun normalizeUrl(input: String): String? {
    val text = input.trim()
    if (text.isEmpty() || text.any { it.isWhitespace() }) return null
    val hasScheme = text.startsWith("http://", true) || text.startsWith("https://", true)
    if (!hasScheme && "://" in text) return null
    val full = when {
        hasScheme -> text
        isLocalHost(hostOf("http://$text") ?: return null) -> "http://$text"
        else -> "https://$text"
    }
    return withoutSignIn(full).takeIf { !hostOf(it).isNullOrEmpty() }
}

/** Without a name and password in front of the host, which would be saved and shown as plain text. */
fun withoutSignIn(url: String): String {
    val start = url.indexOf("://") + 3
    val end = url.indexOfAny(charArrayOf('/', '?', '#'), start).let { if (it < 0) url.length else it }
    val at = url.lastIndexOf('@', end - 1)
    return if (at >= start) url.substring(0, start) + url.substring(at + 1) else url
}

/** The host of an address in lower case, without IPv6 brackets. */
fun hostOf(url: String): String? =
    runCatching { URI(url.substringBefore('#').substringBefore('?')).host }.getOrNull()?.trim('[', ']')?.lowercase()

fun portOf(url: String): Int = runCatching { URI(url.substringBefore('#').substringBefore('?')) }.getOrNull()?.let {
    if (it.port > 0) it.port else if (it.scheme.equals("https", true)) 443 else 80
} ?: 80

private val localSuffixes =
    listOf(".local", ".lan", ".home", ".internal", ".intranet", ".localdomain", ".home.arpa", ".fritz.box", ".ts.net")

/** True for addresses that live on a home network or a private VPN. */
fun isLocalHost(host: String): Boolean {
    val h = host.lowercase().trim('[', ']').removeSuffix(".")
    if (':' in h) return h == "::1" || h.startsWith("fc") || h.startsWith("fd") || Regex("fe[89ab].*").matches(h)
    val ip = h.split('.').map { it.toIntOrNull() }
    if (ip.size == 4 && ip.all { it != null && it in 0..255 }) {
        val (a, b) = ip.map { it!! }
        return a == 10 || a == 127 || (a == 192 && b == 168) || (a == 172 && b in 16..31) ||
            (a == 169 && b == 254) || (a == 100 && b in 64..127)
    }
    return '.' !in h || h == "fritz.box" || localSuffixes.any { h.endsWith(it) }
}

/** Android asks before an app reaches other devices at home. The phone itself is not one of them. */
fun needsLocalAccess(url: String): Boolean {
    val host = hostOf(url).orEmpty()
    return isLocalHost(host) && host != "localhost" && host != "::1" && !(host.startsWith("127.") && host.split('.').size == 4)
}

/** The address without scheme and path: "192.168.0.20:8123". */
fun hostAndPort(url: String): String {
    val host = hostOf(url) ?: return url
    val port = portOf(url)
    return if (port == 80 || port == 443) host else if (':' in host) "[$host]:$port" else "$host:$port"
}

fun isPlainHttp(url: String) = url.startsWith("http://", true)

/** The same address over HTTPS. A port that was written out stays. */
fun toHttps(url: String) = if (isPlainHttp(url)) "https://" + url.substring(7) else url

/**
 * Unencrypted pages are only allowed on the home network or a VPN. A public name counts as home when all
 * its addresses are there, as with a home server's own domain. [lookUp] turns a name into addresses.
 */
fun plainHttpAllowed(url: String, lookUp: (String) -> List<String>): Boolean {
    val host = hostOf(url) ?: return false
    if (isLocalHost(host)) return true
    val found = runCatching { lookUp(host) }.getOrDefault(emptyList())
    return found.isNotEmpty() && found.all { isLocalHost(it.substringBefore('%')) }
}

/** A short form that fits under a tile: ".20:8123" for an IP, "nas:5000" for a name. */
fun shortHost(url: String): String {
    val host = hostOf(url) ?: return url
    val port = portOf(url).let { if (it == 80 || it == 443) "" else ":$it" }
    val name = when {
        ':' in host -> host.takeLast(5)
        host.split('.').let { p -> p.size == 4 && p.all { it.toIntOrNull() != null } } -> "." + host.substringAfterLast('.')
        isLocalHost(host) -> host.substringBefore('.')
        else -> host.removePrefix("www.")
    }
    return name + port
}
