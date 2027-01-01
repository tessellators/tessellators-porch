package io.github.tessellators.tiler

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.webkit.CookieManagerCompat
import androidx.webkit.WebStorageCompat
import androidx.webkit.WebViewFeature

/**
 * Deletes the cookies and page data of a deleted page. [others] are the hosts of the pages that stay. The WebView
 * clears a whole site at once, "example.com" with all names below it, so pages that share one are cleared by hand.
 */
fun forgetSite(context: Context, url: String, others: List<String>) {
    val host = hostOf(url) ?: return
    val cleared = WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA) && others.none { mayShareSite(it, host) } &&
        runCatching { WebStorageCompat.deleteBrowsingDataForSite(WebStorage.getInstance(), url) {} }.isSuccess
    if (!cleared) {
        originOf(url)?.let(WebStorage.getInstance()::deleteOrigin)
        val jar = CookieManager.getInstance()
        val name = if (':' in host) "[$host]" else host
        for (at in setOf(url, "http://$name/", "https://$name/")) {
            val cookies = if (WebViewFeature.isFeatureSupported(WebViewFeature.GET_COOKIE_INFO)) CookieManagerCompat.getCookieInfo(jar, at)
            else jar.getCookie(at)?.split(';').orEmpty()
            cookies.mapNotNull { expired(it, others) }.forEach { jar.setCookie(at, it) }
        }
        jar.flush()
    }
    // The WebView keeps accepted certificates in memory. Those of other pages come back from the store unasked.
    WebView(context).apply { clearSslPreferences(); destroy() }
}

/** The same cookie, already over, or null if one of [others] gets it too. */
fun expired(cookie: String, others: List<String>): String? {
    val parts = cookie.split(';').map { it.trim() }
    fun attribute(name: String) = parts.drop(1).firstOrNull { it.startsWith("$name=", true) }?.substringAfter('=')
    val domain = attribute("domain")?.takeIf { it.startsWith('.') }?.drop(1)
    if (domain != null && others.any { it == domain || it.endsWith(".$domain") }) return null
    return parts[0].substringBefore('=') + "=; Max-Age=0; Path=${attribute("path") ?: "/"}" +
        (domain?.let { "; Domain=$it" } ?: "") + if (parts.any { it.equals("secure", true) }) "; Secure" else ""
}

/** True unless the two are surely separate sites. Errs on the side of "yes". */
fun mayShareSite(a: String, b: String): Boolean {
    fun ends(host: String) = if (':' in host || host.last().isDigit()) host else host.split('.').takeLast(2).joinToString(".")
    return ends(a) == ends(b)
}
