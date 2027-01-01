package io.github.tessellators.tiler

/**
 * Finds out which address asks for a browser-style sign-in. Android names only the host, and another service on
 * the same machine must not get the password. So this keeps the addresses that the page on screen, and the one
 * before it, have asked for. Used from the WebView's own threads too.
 */
class Askers {
    private var before = emptySet<String>()
    private var now = emptySet<String>()
    private var committed = false

    /** The page on screen, or the one that is about to be. */
    @get:Synchronized var page: String? = null
        private set

    /** A new page is requested. The old one can go on asking until the new one is there. */
    @Synchronized fun opens(url: String) {
        if (committed) { before = now; now = emptySet(); committed = false }
        page = originOf(url)
        requests(url)
    }

    @Synchronized fun requests(url: String) { originOf(url)?.let { now = now + it } }

    @Synchronized fun shows() { committed = true }

    /** The full address behind [host], or null if it could be more than one, or none that was seen. */
    @Synchronized fun whoAsks(host: String): String? = (before + now).filter { hostOf(it) == host.trim('[', ']').lowercase() }.singleOrNull()
}

/** What a saved browser-style sign-in belongs to: scheme, host, port and realm. */
fun authKey(origin: String, realm: String) = "auth|$origin|$realm"

/** Versions before 0.3.0 saved these sign-ins without scheme and port, so nobody knows whose they are. */
fun isOldAuthKey(key: String) = key.startsWith("auth|") && !Regex("auth\\|https?://.+:\\d+\\|.*", RegexOption.DOT_MATCHES_ALL).matches(key)

/** Whether a saved sign-in's key belongs to [host], on any port. */
fun isKeyOf(key: String, host: String) = hostOf(key.removePrefix("auth|").substringBefore('|')) == host
