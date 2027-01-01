package io.github.tessellators.tiler

import android.Manifest
import android.app.ActivityManager
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewDatabase
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val model: Model by viewModels()
    private lateinit var root: ComposeView
    private var page by mutableStateOf<PageView?>(null)
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    private val pickFiles = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        fileCallback?.onReceiveValue(onlyShared(WebChromeClient.FileChooserParams.parseResult(it.resultCode, it.data)))
        fileCallback = null
    }

    private val askLocal = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        model.refreshNetwork()
        if (granted) page?.let { if (it.trouble != null) it.reload() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Only clears the bars' own backgrounds. App() picks their icon colour, by what lies behind them.
        val clear = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        enableEdgeToEdge(clear, clear)
        window.isNavigationBarContrastEnforced = false
        CookieManager.getInstance().setAcceptCookie(true)
        model.refreshNetwork()
        root = ComposeView(this).apply { setContent { App() } }
        setContentView(root)
        // Made anew without a note of when the user left: better ask once too often.
        if (savedInstanceState != null && model.lockOn && model.leftAt == null) lock()
    }

    override fun onStart() {
        super.onStart()
        page?.setVisible(true)
        returned()
        // Stay hidden until the lock screen has been drawn, so nothing flashes up on return.
        root.postOnAnimation { root.postOnAnimation { root.visibility = View.VISIBLE } }
    }

    override fun onStop() {
        page?.setVisible(false)
        CookieManager.getInstance().flush()
        model.stopIcons()
        left()
        if (model.offer != null) endNotice()
        root.visibility = View.INVISIBLE
        super.onStop()
    }

    /** In split screen, moving to the other app counts as leaving. */
    override fun onTopResumedActivityChanged(isTop: Boolean) {
        super.onTopResumedActivityChanged(isTop)
        if (isTop) returned() else if (isInMultiWindowMode) left()
    }

    override fun onDestroy() {
        page?.destroy()
        model.open = null
        super.onDestroy()
    }

    private fun left() {
        if (!model.lockOn || model.locked) return
        if (model.leftAt == null) model.leftAt = SystemClock.elapsedRealtime()
        if (model.lockAfter == 0) lock()
    }

    private fun returned() {
        val away = SystemClock.elapsedRealtime() - (model.leftAt ?: return)
        model.leftAt = null
        if (model.lockOn && locksAfter(away, model.lockAfter)) lock()
    }

    private fun lock() {
        model.pinTask = null
        model.locked = true
        WindowCompat.getInsetsController(window, root).hide(WindowInsetsCompat.Type.ime())
    }

    private fun pinDone(task: PinTask) {
        when (task) {
            PinTask.Unlock -> { model.locked = false; return }
            PinTask.TurnOn -> model.say(getString(R.string.lock_on))
            PinTask.Change -> model.say(getString(R.string.pin_changed))
            PinTask.TurnOff -> { model.store.removePin(); model.say(getString(R.string.lock_off)) }
        }
        model.lockOn = model.store.lockOn
        model.lockAfter = model.store.lockAfter
        model.pinTask = null
    }

    private fun open(tile: Tile, dark: Boolean) {
        if (page != null || model.locked) return
        if (!model.localAllowed && needsLocalAccess(tile.url)) allowLocal()
        page = PageView(this, model, tile, dark).also {
            it.onPickFiles = { params, done ->
                fileCallback?.onReceiveValue(null)
                fileCallback = done
                runCatching { pickFiles.launch(params.createIntent()) }.onFailure { fileCallback = null; done.onReceiveValue(null) }
            }
        }
        model.open = tile
    }

    private fun home() { model.open = null }

    private var asked = false
    private fun allowLocal() {
        model.refreshNetwork()
        if (model.localAllowed || Build.VERSION.SDK_INT < 37) return
        // After two refusals Android stops showing its dialog, and only its settings page is left.
        if (asked && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_LOCAL_NETWORK))
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        else { asked = true; askLocal.launch(Manifest.permission.ACCESS_LOCAL_NETWORK) }
    }

    /** The project's pages. A covered row can still have the keyboard's focus, so the lock is checked here. */
    private fun openLink(address: String) {
        if (!model.locked && !openInBrowser(Uri.parse(address))) model.say(getString(R.string.no_browser))
    }

    private fun openUpdate() { model.update?.let { openLink(releasePage(it)) } }

    private fun forgetCerts() {
        model.store.forgetCerts()
        // The WebView also keeps accepted certificates in memory.
        WebView(this).apply { clearSslPreferences(); destroy() }
        model.say(getString(R.string.certificates_forgotten))
    }

    private fun signOutEverywhere() {
        model.asks += Ask(
            getString(R.string.sign_out_title), getString(R.string.sign_out_confirm),
            getString(R.string.sign_out_action), getString(R.string.stay_signed_in),
        ) { yes, _ ->
            if (!yes) return@Ask
            model.store.forgetLogins()
            CookieManager.getInstance().removeAllCookies { CookieManager.getInstance().flush() }
            WebStorage.getInstance().deleteAllData()
            WebViewDatabase.getInstance(this).clearHttpAuthUsernamePassword()
            WebView(this).apply { clearCache(true); destroy() }
            model.say(getString(R.string.signed_out))
        }
    }

    @Composable
    private fun App() {
        val dark = when (model.theme) { AppTheme.System -> isSystemInDarkTheme(); AppTheme.Light -> false; AppTheme.Dark -> true }
        PorchTheme(dark) { Screens(dark) }
    }

    @Composable
    private fun Screens(dark: Boolean) {
        val locked = model.locked
        val isOpen = model.open != null
        val covered = locked || model.pinTask != null
        var size by remember { mutableStateOf(IntSize(1, 1)) }
        var from by remember { mutableStateOf(TransformOrigin.Center) }

        // Bars: hidden only while a page is open in full screen.
        val immersive = isOpen && model.fullScreen && !covered
        val pageInView = isOpen && !covered && page?.shown == true && page?.trouble == null
        val lightBars = if (pageInView) AndroidColor.luminance(page!!.barColor) > 0.4f else !dark
        LaunchedEffect(immersive, lightBars) {
            WindowCompat.getInsetsController(window, root).run {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (immersive) hide(WindowInsetsCompat.Type.systemBars()) else show(WindowInsetsCompat.Type.systemBars())
                isAppearanceLightStatusBars = lightBars
                isAppearanceLightNavigationBars = lightBars
            }
        }
        // With the lock on, the overview of recent apps must not show what the lock hides.
        LaunchedEffect(model.lockOn) { setRecentsScreenshotEnabled(!model.lockOn) }

        // The tiles light up again on every visit, and keep up while they're on screen.
        LaunchedEffect(locked, isOpen, model.localAllowed) {
            if (!locked && !isOpen) repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { model.checkAll(); delay(20_000) } }
        }
        LaunchedEffect(locked, model.updateChecks) {
            if (locked || !model.updateChecks) return@LaunchedEffect
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    if (model.checkForUpdateIfDue() && model.notice == null && !model.settingsOpen)
                        model.say(getString(R.string.update_available, "${model.update}"), Offer(getString(R.string.update_view)) { openUpdate() })
                    delay(60 * 60_000)
                }
            }
        }

        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).onSizeChanged { size = it }) {
            BackHandler(!locked && (isOpen || model.asks.isNotEmpty() || model.editing != null || model.settingsOpen)) {
                when {
                    model.asks.isNotEmpty() -> finishAsk(model.asks.first(), false, emptyList())
                    model.editing != null -> model.editing = null
                    model.settingsOpen -> model.settingsOpen = false
                    page?.back() != true -> home()
                }
            }
            // A covered control must not react to a keyboard either, so nothing below gets the focus or a key.
            val focus = LocalFocusManager.current
            LaunchedEffect(covered) { if (covered) focus.clearFocus(force = true) }
            val out = Modifier.fillMaxSize().onPreviewKeyEvent { covered }
                .focusProperties { onEnter = { if (covered) cancelFocusChange() } }.focusGroup()
            Box(if (covered) out.clearAndSetSemantics {} else out) {
                Box(if (isOpen || model.settingsOpen) Modifier.clearAndSetSemantics {} else Modifier) {
                    HomeScreen(
                        model,
                        onOpen = { tile, at ->
                            from = TransformOrigin(at.x / size.width, at.y / size.height)
                            open(tile, dark)
                        },
                        onAdd = { model.editing = Tile("", "", "") },
                        onAllow = ::allowLocal,
                    )
                }
                AnimatedVisibility(
                    model.settingsOpen,
                    enter = slideInHorizontally(tween(Motion.SLOW)) { it / 6 } + fadeIn(tween(Motion.BASE)),
                    exit = slideOutHorizontally(tween(Motion.BASE)) { it / 6 } + fadeOut(tween(Motion.BASE)),
                ) {
                    SettingsScreen(model, ::forgetCerts, ::signOutEverywhere, ::deleteEverything, ::openLink)
                }
                AnimatedVisibility(
                    isOpen,
                    enter = scaleIn(tween(Motion.SLOW), 0.25f, from) + fadeIn(tween(Motion.BASE)),
                    exit = scaleOut(tween(Motion.SLOW), 0.25f, from) + fadeOut(tween(Motion.BASE)),
                ) {
                    page?.let { p ->
                        PageScreen(model, p, ::home, ::allowLocal) {
                            home()
                            model.editing = model.tiles.firstOrNull { it.id == p.tile.id }
                        }
                        DisposableEffect(p) { onDispose { p.destroy(); if (page === p) page = null } }
                    }
                }
                Sheet(model.editing, { model.editing = null }) { EditContent(model, it) { model.editing = null } }
                Sheet(model.asks.firstOrNull(), { model.asks.firstOrNull()?.let { finishAsk(it, false, emptyList()) } }) { ask ->
                    AskContent(ask) { yes, values -> finishAsk(ask, yes, values) }
                }
                Notice()
            }
            // Appears at once, and opens outwards.
            AnimatedVisibility(covered, enter = EnterTransition.None, exit = scaleOut(tween(Motion.SLOW), 1.25f) + fadeOut(tween(Motion.BASE))) {
                val task = remember(locked) { if (locked) PinTask.Unlock else model.pinTask ?: PinTask.Unlock }
                BackHandler(!locked && covered) { model.pinTask = null }
                key(task) { PinScreen(model.store, task, onCancel = { model.pinTask = null }) { pinDone(task) } }
            }
        }
    }

    /** Android deletes everything at once, including what the WebView keeps, and ends the app. */
    private fun deleteEverything() {
        model.asks += Ask(
            getString(R.string.delete_all_title), getString(R.string.delete_all_confirm),
            getString(R.string.delete_all_action), getString(R.string.cancel),
        ) { yes, _ -> if (yes) getSystemService(ActivityManager::class.java).clearApplicationUserData() }
    }

    /** The message goes, and with it the chance to undo. */
    private fun endNotice() {
        model.notice = null
        model.offer = null
        model.forgetDeleted()
    }

    private fun finishAsk(ask: Ask, yes: Boolean, values: List<String>) {
        if (model.locked || !model.asks.remove(ask)) return
        ask.onResult(yes, values.ifEmpty { ask.fields.map { it.value } })
    }

    @Composable
    private fun BoxScope.Notice() {
        val accessibility = LocalAccessibilityManager.current
        LaunchedEffect(model.noticeCount) {
            if (model.notice == null) return@LaunchedEffect
            val usual = if (model.offer != null) 6000L else 3000L
            // Longer, or until dismissed, for those who asked Android for more time.
            delay(accessibility?.calculateRecommendedTimeoutMillis(usual, containsText = true, containsControls = model.offer != null) ?: usual)
            endNotice()
        }
        var last by remember { mutableStateOf<Pair<String, Offer?>>("" to null) }
        model.notice?.let { last = it to model.offer }
        AnimatedVisibility(
            model.notice != null, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(stableInsets).padding(16.dp),
            enter = slideInVertically(tween(Motion.BASE)) { it } + fadeIn(tween(Motion.BASE)),
            exit = slideOutVertically(tween(Motion.BASE)) { it } + fadeOut(tween(Motion.BASE)),
        ) {
            val colors = MaterialTheme.colorScheme
            Surface(shape = RoundedCornerShape(12.dp), color = colors.inverseSurface, contentColor = colors.inverseOnSurface, shadowElevation = 4.dp) {
                Row(Modifier.heightIn(min = 48.dp).padding(start = 16.dp, end = if (last.second == null) 16.dp else 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(last.first, Modifier.weight(1f, fill = false).padding(vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
                    last.second?.let { offer ->
                        TextButton({ offer.run(); endNotice() }) { Text(offer.label, color = colors.inversePrimary) }
                    }
                }
            }
        }
    }
}
