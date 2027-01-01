package io.github.tessellators.tiler

import android.graphics.Bitmap
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

private const val SAM = "Basic c2FtOmV4YW1wbGUtb25seQ=="

/** Opens real pages from a small server on the device itself. */
@RunWith(AndroidJUnit4::class)
class PagesTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val server = ServerSocket(0)
    private val other = ServerSocket(0)
    /** What the second service on the same host was given. */
    private val leaked = LinkedBlockingQueue<String>()
    private val agents = LinkedBlockingQueue<String>()
    /** The cookies that came with each request for a file. */
    private val files = LinkedBlockingQueue<String>()
    private lateinit var activity: MainActivity
    private lateinit var model: Model

    private fun serve(socket: Socket): Unit = socket.use {
        val input = it.getInputStream().bufferedReader()
        val path = input.readLine()?.split(' ')?.getOrNull(1) ?: return
        val headers = generateSequence { input.readLine()?.ifEmpty { null } }.toList()
        if (path.startsWith("/file")) files.offer(headers.firstOrNull { h -> h.startsWith("Cookie:", true) } ?: "none")
        if (path == "/") headers.firstOrNull { h -> h.startsWith("User-Agent:", true) }?.let(agents::offer)
        val sent = headers.firstOrNull { h -> h.startsWith("Authorization:", true) }?.substringAfter(':')?.trim()
        if (path in setOf("/private", "/file-private") && (sent != SAM || socket.localPort == other.localPort)) {
            if (socket.localPort == other.localPort) leaked.offer(sent ?: "asked")
            it.getOutputStream().run {
                write("HTTP/1.1 401 Unauthorized\r\nWWW-Authenticate: Basic realm=\"Area\"\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); flush()
            }
            return
        }
        if (path == "/moved") {
            it.getOutputStream().run {
                write("HTTP/1.1 302 Found\r\nLocation: http://127.0.0.1:${other.localPort}/file\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); flush()
            }
            return
        }
        val body = when (path.substringBefore('?')) {
            "/" -> """<meta name=viewport content="width=device-width, initial-scale=1"><title>Board</title><body style="background:#123456;color:white"><h1>Board</h1>"""
            "/private" -> "<title>Private</title>Private"
            "/send" -> """<title>Send</title><form method=post action="http://public.example.invalid/"><input name=a value=b><button>Send</button></form>"""
            "/mail" -> """<title>Mail</title><body style="margin:0"><a href="mailto:sam@example.com" style="display:block;height:100vh;background:#abc">Mail</a>"""
            "/file", "/file-cut", "/file-private" -> "file"
            "/upload" -> """<title>Upload</title><body style="margin:0"><input type=file style="display:block;width:100vw;height:100vh;background:#abc">"""
            "/login" -> """<meta name=viewport content="width=device-width"><title>Login</title><form onsubmit="event.preventDefault(); this.remove(); document.body.append('Welcome')">
                <input name=user autocomplete=username><input name=pass type=password><button>Sign in</button></form>"""
            else -> null
        }
        val bytes = body?.let { b -> "<!doctype html>$b".toByteArray() } ?: ByteArray(0)
        it.getOutputStream().run {
            write("HTTP/1.1 ${if (body == null) "404 Not Found" else "200 OK"}\r\nContent-Type: ${if (path.startsWith("/file")) "application/zip" else "text/html"}\r\nContent-Length: ${bytes.size + if (path == "/file-cut") 99 else 0}\r\nConnection: close\r\n\r\n".toByteArray())
            write(bytes); flush()
        }
    }

    @Before fun start() {
        // Android's one-time notice about full screen would cover the app on a new device.
        shell("settings put secure immersive_mode_confirmations confirmed")
        for (server in listOf(server, other)) thread(isDaemon = true) { runCatching { while (true) server.accept().let { s -> thread(isDaemon = true) { runCatching { serve(s) } } } } }
        activity = instrumentation.startActivitySync(
            instrumentation.targetContext.packageManager.getLaunchIntentForPackage(instrumentation.targetContext.packageName)!!,
        ) as MainActivity
        forgetSaved()
        ui { model = ViewModelProvider(activity)[Model::class.java]; model.tiles.clear(); model.store.forgetLogins(); model.store.removePin(); model.lockOn = false; model.locked = false }
    }

    @After fun stop() { forgetSaved(); server.close(); other.close(); ui { activity.finish() } }

    private fun <T> ui(run: () -> T): T {
        val out = AtomicReference<T>()
        instrumentation.runOnMainSync { out.set(run()) }
        return out.get()
    }

    private fun until(what: String, seconds: Int = 30, done: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + seconds * 1000
        while (!done()) {
            if (SystemClock.elapsedRealtime() > end) { shot("failed-" + what.replace(' ', '-')); throw AssertionError("Waited $seconds s for: $what") }
            SystemClock.sleep(100)
        }
    }

    private fun shot(name: String) {
        SystemClock.sleep(600)
        val b = instrumentation.uiAutomation.takeScreenshot() ?: return
        File(instrumentation.targetContext.getExternalFilesDir(null), "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun find(v: View, test: (View) -> Boolean): View? =
        if (test(v)) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it), test) } }

    private fun web(): WebView? = ui { find(activity.window.decorView) { it is WebView } as WebView? }

    private fun js(code: String): String {
        val result = LinkedBlockingQueue<String>()
        val w = web() ?: return ""
        instrumentation.runOnMainSync { w.evaluateJavascript(code) { result.offer(it ?: "null") } }
        return result.poll(10, TimeUnit.SECONDS).orEmpty().trim('"')
    }

    /** Adds a page the way the edit sheet does, and taps its tile. */
    private fun open(path: String, name: String = "Board") {
        ui { model.save(Tile("", name, "http://127.0.0.1:${server.localPort}$path"), null) }
        until("the tile") { tap(name) }
        until("the page") { js("document.readyState") == "complete" && js("location.pathname") == path }
    }

    /** Taps what a screen reader would call [label]. */
    private fun tap(label: String): Boolean {
        val root = instrumentation.uiAutomation.rootInActiveWindow ?: return false
        fun search(n: android.view.accessibility.AccessibilityNodeInfo): android.view.accessibility.AccessibilityNodeInfo? =
            if (n.contentDescription?.toString() == label || n.text?.toString() == label) n
            else (0 until n.childCount).firstNotNullOfOrNull { i -> n.getChild(i)?.let(::search) }
        var node = search(root)
        while (node != null && !node.isClickable) node = node.parent
        return node?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) ?: false
    }

    private fun text(id: Int) = activity.getString(id)

    @Test fun switchesBetweenMobileAndDesktop() {
        open("/")
        shot("page-mobile")
        assertEquals("false", js("matchMedia('(min-width: 769px)').matches"))
        assertTrue(agents.any { "Mobile" in it })
        agents.clear()
        until("the menu") { tap(text(R.string.page_controls)) }
        until("the desktop switch") { tap(text(R.string.desktop_site)) }
        until("the desktop page") { js("matchMedia('(min-width: 769px)').matches") == "true" }
        // The whole width is in view, not a corner of it.
        until("the zoom") { (js("visualViewport.width").toDoubleOrNull() ?: 0.0) > 900 }
        shot("page-desktop")
        val agent = agents.poll(10, TimeUnit.SECONDS).orEmpty()
        assertFalse(agent, "Mobile" in agent || "Android" in agent)
        assertTrue(ui { model.tiles.single().desktop })
        until("the menu") { tap(text(R.string.page_controls)) }
        until("the mobile switch") { tap(text(R.string.mobile_site)) }
        until("the mobile page") { js("matchMedia('(min-width: 769px)').matches") == "false" && (js("visualViewport.width").toDoubleOrNull() ?: 999.0) < 600 }
    }

    @Test fun comesBackAfterACrash() {
        open("/")
        val w = web()!!
        ui { w.loadUrl("chrome://crash") }
        until("the message") { tap(text(R.string.try_again)) }
        until("the page") { js("document.readyState") == "complete" && js("location.pathname") == "/" }
        until("its size") { (js("innerHeight").toDoubleOrNull() ?: 0.0) > 100 }
    }

    @Test fun remembersASignIn() {
        open("/login", "Login")
        js("""(() => { for (const [n, v] of [['user', 'sam'], ['pass', 'example-only']]) { const i = document.querySelector('[name=' + n + ']');
            i.value = v; i.dispatchEvent(new Event('input', { bubbles: true })); } document.querySelector('button').click(); })()""")
        until("the question") { tap(text(R.string.remember)) }
        ui { model.open = null }
        until("the tiles") { web() == null }
        until("the tile") { tap("Login") }
        until("the filled form") { js("document.querySelector('[name=pass]')?.value") == "example-only" }
        assertEquals("sam", js("document.querySelector('[name=user]').value"))
        shot("sign-in-filled")
    }

    /** The page leads to another service at home, whose sign-in is saved too. */
    @Test fun asksBeforeFillingInElsewhere() {
        val there = "http://127.0.0.1:${other.localPort}"
        ui { model.store.saveLogin(there, "sam", "example-only") }
        open("/")
        js("location.href = '$there/login'")
        until("the question") { ui { model.asks.any { it.title == activity.getString(R.string.fill_title, "127.0.0.1:${other.localPort}") } } }
        assertEquals("", js("document.querySelector('[name=pass]').value"))
        shot("sign-in-elsewhere")
        until("filling in") { tap(text(R.string.fill)) }
        until("the filled form") { js("document.querySelector('[name=pass]').value") == "example-only" }
    }

    /** What the page embeds asks for a sign-in that is saved, but only the page itself gets one unasked. */
    @Test fun asksBeforeSigningInAnEmbeddedPage() {
        val there = "http://127.0.0.1:${other.localPort}"
        ui { model.store.saveLogin(authKey(there, "Area"), "sam", "example-only"); model.tiles += Tile("own", "Own", there) }
        open("/")
        js("document.body.append(Object.assign(document.createElement('iframe'), { src: '$there/private' }))")
        until("the question") { ui { model.asks.isNotEmpty() } }
        assertTrue(leaked.toString(), leaked.isNotEmpty() && leaked.all { it == "asked" })
        until("cancelling") { tap(text(R.string.cancel)) }
    }

    @Test fun handsASignInOnlyToItsOwnPort() {
        ui { model.store.saveLogin(authKey("http://127.0.0.1:${server.localPort}", "Area"), "sam", "example-only") }
        open("/private", "Private")
        assertEquals("Private", js("document.body.innerText"))
        ui { model.open = null }
        until("the tiles") { web() == null }
        ui { model.save(Tile("", "Other", "http://127.0.0.1:${other.localPort}/private"), null) }
        until("the tile") { tap("Other") }
        until("the question") { ui { model.asks.isNotEmpty() } }
        assertTrue(ui { "${other.localPort}" in model.asks.first().title })
        shot("sign-in-asked")
        assertTrue(leaked.toString(), leaked.isNotEmpty() && leaked.all { it == "asked" })
        until("cancelling") { tap(text(R.string.cancel)) }
    }

    @Test fun forgetsTheCookiesOfADeletedPage() {
        open("/")
        js("document.cookie = 'a=1; path=/; max-age=9999'; document.cookie = 'b=1; path=/deep; max-age=9999'; localStorage.setItem('c', '1')")
        assertEquals("1", js("localStorage.getItem('c')"))
        ui { model.open = null }
        until("the tiles") { web() == null }
        ui { model.delete(model.tiles.single()); model.forgetDeleted() }
        val jar = android.webkit.CookieManager.getInstance()
        until("the cookies to go") { ui { jar.getCookie("http://127.0.0.1/deep") } == null }
        open("/")
        assertEquals("null", js("localStorage.getItem('c')"))
    }

    @Test fun asksBeforeADownload() {
        open("/")
        js("document.cookie = 'a=1; path=/'")
        val there = "http://127.0.0.1:${other.localPort}"
        for ((from, cookies) in listOf("" to "Cookie: a=1", there to "none")) {
            js("location.href = '$from/file'")
            until("the question") { ui { model.asks.any { it.title == text(R.string.download_title) } } }
            shot("download")
            files.clear()
            SystemClock.sleep(1500)
            assertTrue("Nothing is fetched before the answer", files.isEmpty())
            until("downloading") { tap(text(R.string.download)) }
            assertEquals(cookies, files.poll(30, TimeUnit.SECONDS))
            until("the file") { saved().size == 1 }
            assertEquals("<!doctype html>file", saved().values.single())
            forgetSaved()
        }
    }

    /** Cookies stay behind at a redirect, and half a file is no file. */
    @Test fun followsAndGivesUpDownloads() {
        open("/")
        js("document.cookie = 'a=1; path=/'")
        js("location.href = '/moved'")
        until("the question") { ui { model.asks.any { it.title == text(R.string.download_title) } } }
        files.clear()
        until("downloading") { tap(text(R.string.download)) }
        assertEquals("none", files.poll(30, TimeUnit.SECONDS))
        until("the file") { saved().size == 1 }
        forgetSaved()
        js("location.href = '/file-cut'")
        until("the question") { ui { model.asks.any { it.title == text(R.string.download_title) } } }
        until("downloading") { tap(text(R.string.download)) }
        until("the bad news") { ui { model.notice.orEmpty().startsWith("Couldn't download") } }
        assertTrue(saved().isEmpty())
    }

    /** The WebView has the sign-in, the download hasn't. The result is also a notification, for those who allow them. */
    @Test fun saysWhenADownloadNeedsASignIn() {
        instrumentation.uiAutomation.grantRuntimePermission(activity.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        val notes = activity.getSystemService(android.app.NotificationManager::class.java)
        notes.cancelAll()
        ui { model.store.saveLogin(authKey("http://127.0.0.1:${server.localPort}", "Area"), "sam", "example-only") }
        open("/private", "Private")
        for ((path, result) in listOf("/file-private" to R.string.download_sign_in, "/file" to R.string.download_saved)) {
            js("location.href = '$path'")
            until("the question") { ui { model.asks.any { it.title == text(R.string.download_title) } } }
            val name = ui { model.asks.first().detail }
            until("downloading") { tap(text(R.string.download)) }
            val message = activity.getString(result, name)
            until("the result") { ui { model.notice } == message }
            until("the notification") { notes.activeNotifications.any { it.notification.extras.getString("android.title") == message } }
        }
        assertEquals(1, saved().size)
        notes.cancelAll()
    }

    /** The files that this app put into Downloads, with what is in them. */
    private fun saved(): Map<android.net.Uri, String> {
        val all = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
        return activity.contentResolver.query(all, arrayOf("_id"), "owner_package_name = ?", arrayOf(activity.packageName), null)!!.use { c ->
            generateSequence { if (c.moveToNext()) android.content.ContentUris.withAppendedId(all, c.getLong(0)) else null }.toList()
        }.associateWith { uri -> activity.contentResolver.openInputStream(uri)!!.use { String(it.readBytes()) } }
    }

    private fun forgetSaved() = saved().keys.forEach { activity.contentResolver.delete(it, null, null) }

    /** A picked file reaches the page, but only as shared by its app, never as a path. */
    @Test fun handsPickedFilesToThePage() {
        val resolver = activity.contentResolver
        val file = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            android.content.ContentValues().apply { put(android.provider.MediaStore.Downloads.DISPLAY_NAME, "tiler-test.txt") })!!
        try {
            resolver.openOutputStream(file)!!.use { it.write("picked".toByteArray()) }
            val path = android.net.Uri.fromFile(File(activity.filesDir, "secret"))
            assertEquals(null, onlyShared(arrayOf(path)))
            assertEquals(listOf(file), onlyShared(arrayOf(path, file))!!.toList())
            open("/upload", "Upload")
            ui { (find(activity.window.decorView) { it is PageView } as PageView).onPickFiles = { _, done -> done.onReceiveValue(onlyShared(arrayOf(path, file))) } }
            until("the file") { shell("input tap 500 900"); SystemClock.sleep(700); js("document.querySelector('input').files.length") == "1" }
            js("document.querySelector('input').files[0].text().then(t => document.title = t)")
            until("its text") { js("document.title") == "picked" }
        } finally { resolver.delete(file, null, null) }
    }

    /** What a page is made of follows the same rule as the page. */
    @Test fun loadsNothingUnencryptedFromOutside() {
        open("/")
        js("window.got = ''; fetch('http://public.example.invalid/x', { mode: 'no-cors' }).then(r => window.got = 'answer', () => window.got = 'error')")
        until("an answer") { js("window.got") == "answer" }
    }

    @Test fun keepsFormsEncryptedOutside() {
        open("/send", "Send")
        js("document.querySelector('button').click()")
        until("the message") { ui { find(activity.window.decorView) { it is PageView } as PageView }.trouble == Trouble.Insecure }
        shot("form-refused")
    }

    @Test fun asksBeforeOpeningAnotherApp() {
        open("/mail", "Mail")
        until("the question") {
            shell("input tap 500 900"); SystemClock.sleep(700)
            ui { model.asks.any { it.detail == "mailto:sam@example.com" } }
        }
        shot("open-app")
        until("cancelling") { tap(text(R.string.cancel)) }
        assertTrue(ui { model.asks.isEmpty() })
    }

    @Test fun showsAMessageWhenASiteIsSilent() {
        val closed = ServerSocket(0).use { it.localPort }
        ui { model.save(Tile("", "Silent", "http://127.0.0.1:$closed"), null) }
        until("the tile") { tap("Silent") }
        until("the message", 40) { tap(text(R.string.back_to_tiles)) }
    }

    @Test fun locksOnlyAfterTheChosenTime() {
        assertFalse(ui { model.lockOn })
        ui { model.store.setPin("258046"); model.lockOn = model.store.lockOn; model.chooseLockAfter(5) }
        assertTrue(ui { model.lockOn })
        leaveAndReturn()
        assertFalse("Came back within 5 minutes", ui { model.locked })
        ui { model.chooseLockAfter(0) }
        leaveAndReturn()
        assertTrue("Came back with no time allowed", ui { model.locked })
        shot("locked")
        "258046".forEach { d -> until("key $d") { tap("$d") }; SystemClock.sleep(200) }
        until("unlocking") { !ui { model.locked } }
        ui { model.store.removePin(); model.lockOn = false }
    }

    @Test fun aNewPinHasAtLeastSixDigits() {
        ui { model.pinTask = PinTask.TurnOn }
        fun type(digits: String) = digits.forEach { d -> until("key $d") { tap("$d") }; SystemClock.sleep(200) }
        type("25804")
        assertFalse("Five are too few", tap(text(R.string.pin_use)))
        type("6")
        shot("pin-new")
        until("using it") { tap(text(R.string.pin_use)) }
        type("258046")
        until("the lock") { ui { model.lockOn } }
        assertTrue(ui { model.store.checkPin("258046") })
        ui { model.store.removePin(); model.lockOn = false }
    }

    /** Away from the screen, nobody asks whether a site is back. On return, its page opens by itself. */
    @Test fun restsInTheBackground() {
        val port = ServerSocket(0).use { it.localPort }
        ui { model.save(Tile("", "Silent", "http://127.0.0.1:$port/"), null) }
        until("the tile") { tap("Silent") }
        until("the message", 40) { ui { find(activity.window.decorView) { it is PageView } as PageView? }?.trouble == Trouble.NoAnswer }
        leave()
        SystemClock.sleep(1000)
        val asked = java.util.concurrent.atomic.AtomicInteger()
        ServerSocket(port).use { late ->
            thread(isDaemon = true) { runCatching { while (true) late.accept().let { s -> asked.incrementAndGet(); thread(isDaemon = true) { runCatching { serve(s) } } } } }
            SystemClock.sleep(10_000)
            assertEquals(0, asked.get())
            back()
            until("the page") { js("document.title") == "Board" }
            // The tiles look every 20 seconds, but not from the background either.
            ui { model.open = null }
            until("the tiles") { web() == null }
            leave()
            SystemClock.sleep(2000)
            val before = asked.get()
            SystemClock.sleep(22_000)
            assertEquals(before, asked.get())
            back()
            until("the next look") { asked.get() > before }
        }
    }

    /** The same small server with a certificate that it made itself. */
    private fun ownCertificate(): ServerSocket {
        val alias = "tiler-test-server"
        java.security.KeyPairGenerator.getInstance("RSA", "AndroidKeyStore").run {
            initialize(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_DECRYPT)
                    .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1, KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE, KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1).build(),
            )
            generateKeyPair()
        }
        val keys = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val managers = javax.net.ssl.KeyManagerFactory.getInstance(javax.net.ssl.KeyManagerFactory.getDefaultAlgorithm()).apply { init(keys, null) }.keyManagers
        val context = javax.net.ssl.SSLContext.getInstance("TLS").apply { init(managers, null, null) }
        return context.serverSocketFactory.createServerSocket(0)
    }

    private fun trouble() = ui { (find(activity.window.decorView) { it is PageView } as PageView?)?.trouble }

    @Test fun acceptsAnOwnCertificateOnlyWhereNoValidOneWasSeen() {
        val secure = ownCertificate()
        thread(isDaemon = true) { runCatching { while (true) secure.accept().let { s -> thread(isDaemon = true) { runCatching { serve(s) } } } } }
        val key = "127.0.0.1:${secure.localPort}"
        ui { model.save(Tile("", "Safe", "https://$key/"), null) }
        until("the tile") { tap("Safe") }
        until("the question") { ui { model.asks.any { it.title == activity.getString(R.string.trust_title, "127.0.0.1") } } }
        until("trusting") { tap(text(R.string.trust)) }
        until("the page") { js("document.title") == "Board" }
        SystemClock.sleep(1000)
        assertFalse("An own certificate is not a valid one", ui { model.store.wasValid(key) })
        ui { model.open = null }
        until("the tiles") { web() == null }

        ui { WebView(activity).apply { clearSslPreferences(); destroy() }; model.store.sawValid(key) }
        until("the tile") { tap("Safe") }
        until("the message") { trouble() == Trouble.Invalid }
        assertTrue(ui { model.asks.isEmpty() })
        shot("certificate-refused")
        ui { model.store.forgetCerts() }
        secure.close()
    }

    /** Goes through the controls with Tab, and presses each one. */
    private fun pressEverything() = repeat(8) { shell("input keyevent KEYCODE_TAB"); shell("input keyevent KEYCODE_ENTER"); SystemClock.sleep(300) }

    private fun touched() = ui { model.settingsOpen || model.editing != null || model.open != null }

    @Test fun aKeyboardReachesNothingBehindTheLock() {
        ui { model.tiles += Tile("1", "Board", "http://127.0.0.1:${server.localPort}/"); model.locked = true }
        SystemClock.sleep(1000)
        pressEverything()
        assertTrue(ui { model.locked })
        assertFalse(touched())
        // The same keys do reach it without the lock.
        ui { model.locked = false }
        SystemClock.sleep(1000)
        pressEverything()
        assertTrue(touched())
        ui { model.settingsOpen = false; model.editing = null; model.open = null }
    }

    private fun leaveAndReturn() { leave(); back() }

    private fun leave() {
        shell("input keyevent KEYCODE_HOME")
        until("leaving") { !ui { activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) } }
    }

    private fun back() {
        shell("am start -n ${activity.packageName}/${MainActivity::class.java.name}")
        until("returning") { ui { activity.lifecycle.currentState == androidx.lifecycle.Lifecycle.State.RESUMED } }
        SystemClock.sleep(500)
    }

    private fun shell(command: String) = instrumentation.uiAutomation.executeShellCommand(command).use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
}
