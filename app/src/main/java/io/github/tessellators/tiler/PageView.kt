package io.github.tessellators.tiler

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.net.http.SslError
import android.os.Environment
import android.os.SystemClock
import android.text.format.Formatter
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.view.ViewGroup
import android.webkit.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.ScriptHandler
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.ByteArrayInputStream

/** Why a page isn't showing. */
enum class Trouble { NoNetwork, Away, Blocked, NoAnswer, UnknownName, Untrusted, Invalid, Insecure, Crashed }

/** What a file app handed over, without direct paths: those could name a file in Tiler's own storage. */
fun onlyShared(files: Array<Uri>?): Array<Uri>? = files?.filter { it.scheme == "content" }?.toTypedArray()?.ifEmpty { null }

/** One open page: a WebView, its pull-to-refresh frame and what the UI needs to know about it. */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
class PageView(private val activity: Activity, private val model: Model, tile: Tile, private val dark: Boolean) : SwipeRefreshLayout(activity) {
    var tile by mutableStateOf(tile)
        private set
    /** The address on screen, for the page controls. */
    var address by mutableStateOf(tile.url)
        private set
    var progress by mutableFloatStateOf(0f)
    var trouble by mutableStateOf<Trouble?>(null)
    var shown by mutableStateOf(false)
    var barColor by mutableIntStateOf(activity.getColor(R.color.background))
    var fullView by mutableStateOf<View?>(null)
    var onPickFiles: ((WebChromeClient.FileChooserParams, ValueCallback<Array<Uri>>) -> Unit)? = null

    private val store = model.store
    private val scope: CoroutineScope = MainScope()
    private val visible = MutableStateFlow(true)
    // The refresh layout only ever sizes the first child it saw, so WebViews come and go inside this one.
    private val holder = FrameLayout(activity).also(::addView)
    private var web: WebView? = null
    private var loading: Job? = null
    private var failedUrl: String? = null
    private var fullViewDone: WebChromeClient.CustomViewCallback? = null

    // Pull to refresh starts only once the page says the touch began at the top.
    private var pageAtTop = false
    private var firstTouch = false

    private var triedLogin: Triple<String, String, String>? = null
    /** Other addresses at home where the user agreed to fill in the saved sign-in, for as long as this page is open. */
    private val mayFill = mutableSetOf<String>()
    private val askers = Askers()
    /** Names outside the usual local ones that turned out to be at home. */
    private val plainHosts = mutableSetOf<String>()
    /** Addresses whose certificate no authority vouched for while this page was open. */
    private val unproven = mutableSetOf<String>()
    private val certAsks = mutableMapOf<String, MutableList<SslErrorHandler>>()

    init {
        val colors = if (dark) DarkColors else LightColors
        setColorSchemeColors(colors.primary.toArgb())
        setProgressBackgroundColorSchemeColor(colors.surfaceContainerHigh.toArgb())
        setOnChildScrollUpCallback { _, _ -> if (firstTouch) (web?.scrollY ?: 0) > 0 else !pageAtTop }
        setOnRefreshListener { reload() }
        // The app already makes room for bars and keyboard, so the page only learns about the camera cutout.
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            if (!model.fullScreen) WindowInsetsCompat.CONSUMED
            else WindowInsetsCompat.Builder(insets)
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.NONE)
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.NONE).build()
        }
        createWeb()
        load(tile.url)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        firstTouch = ev.actionMasked == MotionEvent.ACTION_DOWN
        if (firstTouch) pageAtTop = false
        return super.onInterceptTouchEvent(ev)
    }

    private fun createWeb() {
        // Pages that have a dark and a light look follow the theme of this context.
        val w = WebView(ContextThemeWrapper(activity, if (dark) R.style.Page_Dark else R.style.Page_Light))
        web = w
        w.setBackgroundColor((if (dark) DarkColors else LightColors).background.toArgb())
        w.overScrollMode = View.OVER_SCROLL_NEVER
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            allowContentAccess = false
            allowFileAccess = false
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            safeBrowsingEnabled = false
        }
        // Home dashboards embed each other. Elsewhere, cookies of third parties are mostly tracking.
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, isLocalHost(hostOf(tile.url).orEmpty()))
        // Pages elsewhere don't even see that there is an app. The list can't grow later: the WebView crashes if it
        // changes while a page loads.
        val own = mayTalk(tile.url, model.tiles.map { it.url } + store.loginOrigins)
        WebViewCompat.addWebMessageListener(w, "tilerApp", own) { _, message, origin, isMainFrame, reply ->
            // A page can send anything here.
            val data = message.data?.takeIf { it.length < 4000 }?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (data != null) onPageMessage(data, origin.toString(), isMainFrame, reply)
        }
        WebViewCompat.addDocumentStartJavaScript(w, PAGE_SCRIPT, own)
        phoneAgent = w.settings.userAgentString
        applyDesktop(w)
        w.webViewClient = Client()
        w.webChromeClient = Chrome()
        w.setDownloadListener { url, agent, disposition, mime, size -> download(url, agent, disposition, mime, size) }
        if (!visible.value) w.onPause()
        holder.addView(w, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    // Desktop or mobile

    private var phoneAgent = ""
    private var desktopScript: ScriptHandler? = null

    private fun applyDesktop(w: WebView) {
        desktopScript?.remove()
        desktopScript = if (tile.desktop) WebViewCompat.addDocumentStartJavaScript(w, DESKTOP_SCRIPT, setOf("*")) else null
        w.settings.userAgentString = if (tile.desktop) desktopAgent(phoneAgent) else null
        if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
            val phone = WebSettingsCompat.getUserAgentMetadata(w.settings)
            WebSettingsCompat.setUserAgentMetadata(
                w.settings,
                UserAgentMetadata.Builder(phone).setMobile(!tile.desktop).setPlatform(if (tile.desktop) "Linux" else "Android").build(),
            )
        }
    }

    fun toggleDesktop() {
        tile = tile.copy(desktop = !tile.desktop)
        model.setDesktop(tile)
        shown = false
        // A reload keeps the zoom of the other view, which would show only a corner of the desktop page.
        web?.let { holder.removeView(it); it.destroy() }
        createWeb()
        load(address)
    }

    // Loading and trouble

    /** Opens [url], over HTTPS if it is a plain address outside the home network. */
    private fun load(url: String) {
        begin(url)
        if (!isPlainHttp(url) || isLocalHost(hostOf(url).orEmpty())) { web?.loadUrl(url); return }
        scope.launch {
            val safe = safeUrl(url)
            if (safe != url) {
                // A site that sends its HTTPS visitors back to HTTP would go round in circles.
                val now = SystemClock.elapsedRealtime()
                if (upgraded == safe && now - upgradedAt < 5000) { fail(url, Trouble.Insecure); return@launch }
                upgraded = safe
                upgradedAt = now
                begin(safe)
            } else plainHosts += hostOf(url).orEmpty()
            web?.loadUrl(safe)
        }
    }

    private var upgraded = ""
    private var upgradedAt = 0L

    fun reload() {
        val w = web
        if (w == null) { createWeb(); load(failedUrl ?: tile.url); return }
        val url = failedUrl
        if (url != null) load(url) else { begin(w.url ?: tile.url); w.reload() }
    }

    private fun begin(url: String) {
        trouble = null
        failedUrl = null
        var committed = false
        onCommit = { committed = true }
        loading?.cancel()
        // The WebView can hang for minutes on a silent address. This finds out in seconds.
        loading = scope.launch {
            if (!answers(url, 5000)) {
                delay(1500)
                if (!committed && trouble == null) { web?.stopLoading(); fail(url, Trouble.NoAnswer) }
            }
        }
    }

    private var onCommit: () -> Unit = {}

    private fun fail(url: String, reason: Trouble) {
        loading?.cancel()
        isRefreshing = false
        model.refreshNetwork()
        failedUrl = url
        val local = isLocalHost(hostOf(url).orEmpty())
        trouble = when {
            reason != Trouble.NoAnswer && reason != Trouble.UnknownName -> reason
            model.network() == Model.Net.None -> Trouble.NoNetwork
            local && model.network() == Model.Net.Mobile -> Trouble.Away
            needsLocalAccess(url) && !model.localAllowed -> Trouble.Blocked
            else -> reason
        }
        if (trouble in setOf(Trouble.Untrusted, Trouble.Invalid, Trouble.Insecure, Trouble.Crashed)) return
        // Opens by itself as soon as the site is back.
        loading = scope.launch {
            while (true) {
                delay(4000)
                visible.first { it }
                if (!model.locked && answers(url)) { load(url); break }
            }
        }
    }

    // Navigation

    /** Goes back within the page. False if there is nowhere to go. */
    fun back(): Boolean {
        if (fullView != null) { leaveFullView(); return true }
        val w = web ?: return false
        if (trouble != null || !w.canGoBack()) return false
        w.goBack()
        return true
    }

    private fun leaveFullView() { fullView = null; fullViewDone?.onCustomViewHidden(); fullViewDone = null }

    fun openInBrowser(url: Uri = Uri.parse(web?.url?.takeIf { it.startsWith("http") } ?: tile.url)) {
        if (!model.locked && !activity.openInBrowser(url)) model.say(str(R.string.no_browser))
    }

    /** Hands a link to another app, after asking. */
    private fun openInApp(url: Uri) {
        if (!opensInApp(url.scheme)) { model.say(str(R.string.link_refused)); return }
        val title = str(R.string.open_app_title)
        if (model.asks.any { it.title == title }) return
        model.ask(title, str(R.string.open_app_body), str(R.string.open_app), str(R.string.cancel), detail = url.toString().take(300)) { yes, _ ->
            if (yes) runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE)) }
                .onFailure { model.say(str(R.string.no_app_for_link)) }
        }
    }

    /** Rests while the app is not on screen: no page work, and no looking whether a site is back. */
    fun setVisible(on: Boolean) {
        visible.value = on
        if (on) web?.onResume() else web?.onPause()
    }

    fun setLocked(locked: Boolean) {
        visibility = if (locked) View.INVISIBLE else View.VISIBLE
        if (locked) web?.clearFocus()
    }

    fun destroy() {
        scope.cancel()
        CookieManager.getInstance().flush()
        certAsks.values.flatten().forEach { it.cancel() }
        web?.let { holder.removeView(it); it.destroy() }
        web = null
    }

    /** Asks, and hands the file to Android's download service, or fetches it itself if it is at home. */
    private fun download(url: String, agent: String, disposition: String?, mime: String?, size: Long) {
        if (!url.startsWith("http")) { model.say(str(R.string.download_unsupported)); return }
        val page = address
        scope.launch {
            val safe = safeUrl(url)
            val home = atHome(safe)
            // Without invisible characters, which can make the end of a name look like another.
            val name = URLUtil.guessFileName(safe, disposition, mime).replace(Regex("[\\p{Cc}\\p{Cf}]"), "")
            val title = str(R.string.download_title)
            if (model.asks.any { it.title == title }) return@launch
            val body = if (size > 0) str(R.string.download_body_size, hostAndPort(safe), Formatter.formatShortFileSize(activity, size))
            else str(R.string.download_body, hostAndPort(safe))
            model.ask(title, body, str(R.string.download), str(R.string.cancel), detail = name) { yes, _ ->
                if (yes && home) {
                    val cancel = DownloadService.start(activity, safe, page, name, agent)
                    if (cancel == null) model.say(str(R.string.download_not_started))
                    else model.say(str(R.string.downloading, name), Offer(str(R.string.cancel), cancel))
                } else if (yes) fetch(safe, page, name, agent, mime)
            }
        }
    }

    private fun fetch(url: String, page: String, name: String, agent: String, mime: String?) {
        val request = DownloadManager.Request(Uri.parse(url)).setMimeType(mime).setTitle(name)
            .addRequestHeader("User-Agent", agent)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
        // The service repeats these wherever it is sent, so they go along only to the address of the page itself.
        if (sameOrigin(url, page)) CookieManager.getInstance().getCookie(url)?.let { request.addRequestHeader("Cookie", it) }
        activity.getSystemService(DownloadManager::class.java).enqueue(request)
        model.say(str(R.string.downloading, name))
    }

    // Sign-ins

    private fun onPageMessage(m: JSONObject, origin: String, mainFrame: Boolean, reply: JavaScriptReplyProxy) {
        if (m.optString("t") == "touch") { pageAtTop = m.optBoolean("top"); return }
        // Passwords only ever go to, and come from, the page itself, and never over an open connection outside home.
        if (!mainFrame || !(origin.startsWith("https://") || isLocalHost(hostOf(origin).orEmpty()) || hostOf(origin) in plainHosts)) return
        when (m.optString("t")) {
            "form" -> {
                triedLogin = null // The form is back, so the last try failed.
                val (user, pass) = store.login(origin) ?: return
                fun fill() = reply.postMessage(JSONObject().put("user", user).put("pass", pass).toString())
                if (origin in mayFill || fillsUnasked(origin, tile.url)) { fill(); return }
                val title = str(R.string.fill_title, hostAndPort(origin))
                if (model.asks.any { it.title == title }) return
                model.ask(title, str(R.string.fill_body), str(R.string.fill), str(R.string.not_now), detail = origin) { yes, _ ->
                    if (yes) { mayFill += origin; fill() }
                }
            }
            "tried" -> triedLogin = Triple(origin, m.optString("user"), m.optString("pass"))
            "noform" -> {
                val (at, user, pass) = triedLogin ?: return
                triedLogin = null
                val title = str(R.string.remember_title)
                if (at != origin || store.login(at) == user to pass || model.asks.any { it.title == title }) return
                model.ask(
                    title, str(R.string.remember_body, hostAndPort(at)), str(R.string.remember), str(R.string.not_now),
                ) { yes, _ -> if (yes) store.saveLogin(at, user, pass) }
            }
        }
    }

    private fun str(id: Int, vararg args: Any) = activity.getString(id, *args)

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url
            // Redirects show up only here, not in shouldInterceptRequest.
            if (!request.isForMainFrame) { askers.requests(url.toString()); return false }
            if (url.scheme == "http" || url.scheme == "https") {
                askers.opens(url.toString())
                val host = hostOf(url.toString()).orEmpty()
                if (url.scheme == "https" || isLocalHost(host) || host in plainHosts) return false
                load(url.toString())
                return true
            }
            if (url.scheme in setOf("about", "blob", "data", "javascript")) return false
            if (request.hasGesture()) openInApp(url)
            return true
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val url = request.url.toString()
            if (request.isForMainFrame) askers.opens(url) else askers.requests(url)
            // Forms, and what a page is made of, are loaded without asking shouldOverrideUrlLoading.
            if (!goesInTheOpen(url, ::lookUp)) return null
            if (request.isForMainFrame) scope.launch { fail(url, Trouble.Insecure) }
            return WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) { progress = 0.05f }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) { if (url.startsWith("http")) address = url }

        override fun onPageCommitVisible(view: WebView, url: String) {
            onCommit()
            askers.shows()
            isRefreshing = false
            if (trouble == null) { shown = true; noteCertificate(view, url) }
            readBarColor(view)
        }

        /** A page that opened with a certificate nobody had to accept has a valid one. */
        private fun noteCertificate(view: WebView, url: String) {
            val cert = view.certificate?.x509Certificate ?: return
            if (!url.startsWith("https://", true) || originOf(view.url.orEmpty()) != originOf(url)) return
            val key = "${hostOf(url) ?: return}:${portOf(url)}"
            if (key !in unproven && store.trustedCert(key) != fingerprint(cert)) store.sawValid(key)
        }

        override fun onPageFinished(view: WebView, url: String) {
            isRefreshing = false
            CookieManager.getInstance().flush()
            if (trouble != null) return
            onCommit()
            shown = true
            readBarColor(view)
            if (model.icons[tile.id] == null && !model.isFetchingIcon(tile.id)) model.fetchIcon(tile)
            scope.launch { delay(1500); readBarColor(view) }
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (!request.isForMainFrame || trouble != null) return
            val reason = when (error.errorCode) {
                ERROR_HOST_LOOKUP -> Trouble.UnknownName
                ERROR_FAILED_SSL_HANDSHAKE -> Trouble.Untrusted
                else -> Trouble.NoAnswer
            }
            fail(request.url.toString(), reason)
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            val cert = error.certificate.x509Certificate
            val host = hostOf(error.url)
            if (cert == null || host == null || !model.isOwn(error.url)) { handler.cancel(); return }
            val key = "$host:${portOf(error.url)}"
            val print = fingerprint(cert)
            val step = certStep(host, print, store.trustedCert(key), store.wasValid(key))
            if (step != CertStep.Refuse) unproven += key
            if (step == CertStep.Accept) { handler.proceed(); return }
            if (step == CertStep.Refuse) {
                handler.cancel()
                // Only the page itself is worth a message, not a picture in it from elsewhere.
                if (!shown || askers.page == originOf(error.url)) fail(error.url, Trouble.Invalid)
                return
            }
            certAsks["$key|$print"]?.let { it += handler; return }
            certAsks["$key|$print"] = mutableListOf(handler)
            val url = error.url
            model.ask(
                str(when (step) { CertStep.Ask -> R.string.trust_title; CertStep.Warn -> R.string.trust_warn_title; else -> R.string.trust_changed_title }, host),
                str(when (step) { CertStep.Ask -> R.string.trust_body; CertStep.Warn -> R.string.trust_warn_body; else -> R.string.trust_changed_body }),
                str(if (step == CertStep.Warn) R.string.trust_anyway else R.string.trust), str(R.string.dont_trust),
                detail = str(
                    R.string.certificate_details, cert.issuerX500Principal.name.take(80),
                    java.text.DateFormat.getDateInstance().format(cert.notAfter), print,
                ),
                risky = step == CertStep.Warn,
            ) { yes, _ ->
                val waiting = certAsks.remove("$key|$print").orEmpty()
                if (yes) { store.trustCert(key, print); waiting.forEach { it.proceed() } }
                else { waiting.forEach { it.cancel() }; if (!shown) fail(url, Trouble.Untrusted) }
            }
        }

        override fun onReceivedHttpAuthRequest(view: WebView, handler: HttpAuthHandler, host: String, realm: String) {
            val asker = askers.whoAsks(host)
            val key = asker?.let { authKey(it, realm) }
            val saved = key?.let(store::login)
            // Only the page in front of the user gets a saved sign-in unasked, not what it embeds.
            if (saved != null && asker == askers.page && handler.useHttpAuthUsernamePassword()) { handler.proceed(saved.first, saved.second); return }
            loading?.cancel()
            model.ask(
                str(R.string.sign_in_title, asker?.let(::hostAndPort) ?: host),
                if (key != null) str(R.string.sign_in_body) else str(R.string.sign_in_unsure, host), str(R.string.sign_in), str(R.string.cancel),
                fields = listOf(Ask.Field(str(R.string.username), saved?.first.orEmpty()), Ask.Field(str(R.string.password), secret = true)),
            ) { yes, (user, pass) ->
                if (yes) { key?.let { store.saveLogin(it, user, pass) }; handler.proceed(user, pass) } else handler.cancel()
            }
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            holder.removeView(view)
            view.destroy()
            web = null
            fail(address, Trouble.Crashed)
            return true
        }
    }

    private fun readBarColor(view: WebView) = view.evaluateJavascript(
        """(() => { const c = document.createElement('canvas').getContext('2d');
        const m = document.querySelector('meta[name=theme-color]')?.content;
        const seen = s => s && s !== 'transparent' && s !== 'rgba(0, 0, 0, 0)';
        const b = document.body && getComputedStyle(document.body).backgroundColor;
        const h = getComputedStyle(document.documentElement).backgroundColor;
        c.fillStyle = '#ffffff'; c.fillStyle = m || (seen(b) ? b : seen(h) ? h : '#ffffff'); return c.fillStyle; })()""",
    ) { runCatching { barColor = Color.parseColor(it.trim('"')) } }

    private inner class Chrome : WebChromeClient() {
        /** Pages may log anything, so it stays out of the phone's log. */
        override fun onConsoleMessage(message: android.webkit.ConsoleMessage) = true

        override fun onProgressChanged(view: WebView, value: Int) { progress = value / 100f }

        private fun says(url: String) = str(R.string.page_says, hostAndPort(url))

        override fun onShowCustomView(view: View, callback: CustomViewCallback) { fullView = view; fullViewDone = callback }
        override fun onHideCustomView() { fullView = null; fullViewDone = null }

        override fun onShowFileChooser(view: WebView, done: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
            val pick = onPickFiles ?: return false
            pick(params, done)
            return true
        }

        override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult): Boolean {
            model.ask(says(url), message.take(1000), str(R.string.close), null) { _, _ -> result.confirm() }
            return true
        }

        override fun onJsConfirm(view: WebView, url: String, message: String, result: JsResult): Boolean {
            model.ask(says(url), message.take(1000), str(R.string.page_agree), str(R.string.cancel)) { yes, _ -> if (yes) result.confirm() else result.cancel() }
            return true
        }

        override fun onJsPrompt(view: WebView, url: String, message: String, value: String?, result: JsPromptResult): Boolean {
            model.ask(says(url), message.take(1000), str(R.string.page_agree), str(R.string.cancel), fields = listOf(Ask.Field(str(R.string.answer), value.orEmpty()))) { yes, v ->
                if (yes) result.confirm(v[0]) else result.cancel()
            }
            return true
        }

        override fun onJsBeforeUnload(view: WebView, url: String, message: String, result: JsResult): Boolean {
            model.ask(str(R.string.leave_title), str(R.string.leave_body), str(R.string.leave), str(R.string.stay)) { yes, _ ->
                if (yes) result.confirm() else result.cancel()
            }
            return true
        }
    }
}
