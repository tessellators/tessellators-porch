package io.github.tessellators.tiler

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
    if (':' in h) {
        // By the value of the first group: "fc::1" is 00fc and not one of these ranges.
        val first = h.substringBefore(':').takeIf { it.length <= 4 }?.toIntOrNull(16) ?: return h == "::1"
        return first and 0xfe00 == 0xfc00 || first and 0xffc0 == 0xfe80
    }
    val labels = h.split('.')
    // A browser reads a name that ends in a number as an IPv4 address, also "134744072", "0x8.8.8.8" and, in
    // base 8, "010.8.8.8". Only the usual form is accepted, so that both sides mean the same address.
    if (Regex("[0-9]+|0x[0-9a-f]*").matches(labels.last())) {
        if (labels.size != 4 || labels.any { !Regex("0|[1-9][0-9]{0,2}").matches(it) || it.toInt() > 255 }) return false
        val (a, b) = labels.map { it.toInt() }
        return a == 10 || a == 127 || (a == 192 && b == 168) || (a == 172 && b in 16..31) ||
            (a == 169 && b == 254) || (a == 100 && b in 64..127)
    }
    return h.isNotEmpty() && '.' !in h || h == "fritz.box" || localSuffixes.any { h.endsWith(it) }
}

/** Android asks before an app reaches other devices at home. The phone itself is not one of them. */
fun needsLocalAccess(url: String): Boolean {
    val host = hostOf(url).orEmpty()
    return isLocalHost(host) && host != "localhost" && host != "::1" && !(host.startsWith("127.") && host.split('.').size == 4)
}

/** Scheme, host and port of a web address, with the port always written out: "https://nas:443". */
fun originOf(url: String): String? {
    val scheme = if (isPlainHttp(url)) "http" else if (url.startsWith("https://", true)) "https" else return null
    val host = hostOf(url)?.ifEmpty { null } ?: return null
    return "$scheme://${if (':' in host) "[$host]" else host}:${portOf(url)}"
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
fun plainHttpAllowed(url: String, lookUp: (String) -> List<String>): Boolean = leadsHome(url, lookUp)

/** Whether the host of [url] is on the home network or a VPN, by its name or by all its addresses. */
fun leadsHome(url: String, lookUp: (String) -> List<String>): Boolean {
    val host = hostOf(url) ?: return false
    if (isLocalHost(host)) return true
    val found = runCatching { lookUp(host) }.getOrDefault(emptyList())
    return found.isNotEmpty() && found.all { isLocalHost(it.substringBefore('%')) }
}

/** Whether this request would go unencrypted to somewhere outside the home network. */
fun goesInTheOpen(url: String, lookUp: (String) -> List<String>): Boolean = isPlainHttp(url) && !plainHttpAllowed(url, lookUp)

/** Whether [url] is at the same address as [page]: same protocol, name and port. */
fun sameOrigin(url: String, page: String): Boolean = originOf(url).let { it != null && it == originOf(page) }

/** What to do about a certificate that no authority vouches for. */
enum class CertStep { Accept, Refuse, Ask, AskChanged, Warn }

/**
 * [trusted] is the fingerprint the user accepted for this address, [wasValid] whether it had a valid certificate
 * before. By the name alone, not by a look-up: whoever runs the network also answers those.
 */
fun certStep(host: String, print: String, trusted: String?, wasValid: Boolean): CertStep = when {
    wasValid -> CertStep.Refuse
    trusted == print -> CertStep.Accept
    !isLocalHost(host) -> CertStep.Warn
    trusted != null -> CertStep.AskChanged
    else -> CertStep.Ask
}

/**
 * Whether a saved sign-in may be filled in without asking: over HTTPS, where the certificate proves who gets it, or
 * at the very address of the open page's tile.
 */
fun fillsUnasked(origin: String, tileUrl: String): Boolean =
    origin.startsWith("https://", true) || originOf(origin).let { it != null && it == originOf(tileUrl) }

/**
 * The addresses whose pages may talk to the app, in the form the WebView takes: the page of the tile, its host with
 * and without encryption, the names next to it, such as "auth.example.com" for "grafana.example.com", and [others].
 */
fun mayTalk(tileUrl: String, others: List<String>): Set<String> {
    val rules = (others + tileUrl).mapNotNullTo(mutableSetOf(), ::originOf)
    val host = hostOf(tileUrl)?.ifEmpty { null } ?: return rules
    val name = if (':' in host) "[$host]" else host
    rules += listOf("http://$name", "https://$name")
    val parent = host.substringAfter('.', "")
    if (parent.isEmpty() || ':' in host || host.last().isDigit()) return rules
    if (isLocalHost(host)) rules += listOf("http://*.$parent", "https://*.$parent")
    else if ('.' in parent) rules += listOf("https://$parent", "https://*.$parent")
    return rules
}

/** Kinds of links that may open another app, after asking. Anything else could reach into apps nobody thinks of. */
private val appLinks = setOf("mailto", "tel", "sms", "smsto", "geo", "market", "ssh", "sftp", "vnc", "rdp", "rtsp")
fun opensInApp(scheme: String?) = scheme?.lowercase() in appLinks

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
