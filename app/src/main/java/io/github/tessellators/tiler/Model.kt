package io.github.tessellators.tiler

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.IOException
import java.util.UUID

/** More questions at once than this are not meant for a person. */
const val MAX_ASKS = 5

/** A question shown inside the app, so it can never float above the lock screen. */
class Ask(
    val title: String,
    val body: String,
    val yes: String,
    val no: String?,
    val detail: String? = null,
    val fields: List<Field> = emptyList(),
    /** Makes "no" the button that stands out. */
    val risky: Boolean = false,
    val onResult: (yes: Boolean, values: List<String>) -> Unit,
) {
    class Field(val label: String, val value: String = "", val secret: Boolean = false)
}

class TileIcon(val bitmap: Bitmap) { val look = lookOf(bitmap) }

/** What a short message offers to do. */
class Offer(val label: String, val run: () -> Unit)

class Model(app: Application) : AndroidViewModel(app) {
    val store = Store(app)
    val reader = SiteReader(store)

    var locked by mutableStateOf(store.lockOn)
    /** A PIN is being set, changed or removed, on top of everything else. */
    var pinTask by mutableStateOf<PinTask?>(null)
    var lockOn by mutableStateOf(store.lockOn)
    var lockAfter by mutableIntStateOf(store.lockAfter)
    /**
     * When the user left, in time since the phone started, which nobody can turn back. Kept here, because Android
     * can make the activity anew while the app is in the background.
     */
    var leftAt: Long? = null

    val tiles = mutableStateListOf<Tile>().apply { addAll(store.tiles) }
    val icons = mutableStateMapOf<String, TileIcon>()
    val online = mutableStateMapOf<String, Boolean>()
    var atHome by mutableStateOf(true)
    var localAllowed by mutableStateOf(true)

    var open by mutableStateOf<Tile?>(null)
    /** The tile being edited. A blank id means a new one. */
    var editing by mutableStateOf<Tile?>(null)
    var settingsOpen by mutableStateOf(false)
    val asks = mutableStateListOf<Ask>()
    var fullScreen by mutableStateOf(store.fullScreen)
        private set
    var theme by mutableStateOf(store.theme)
        private set
    var tileSize by mutableStateOf(store.tileSize)
        private set
    var asList by mutableStateOf(store.asList)
        private set
    var fromTop by mutableStateOf(store.fromTop)
        private set
    var updateChecks by mutableStateOf(store.updateChecks)
        private set
    /** A newer version than this one, if a check found it. */
    var update by mutableStateOf(Version.newer(BuildConfig.VERSION_NAME, store.newestSeen))
        private set
    var updateState by mutableStateOf(UpdateState.Idle)
        private set
    var notice by mutableStateOf<String?>(null)
    var offer by mutableStateOf<Offer?>(null)
    var noticeCount by mutableIntStateOf(0)

    init {
        viewModelScope.launch {
            tiles.toList().forEach { t ->
                val f = store.iconFile(t.id)
                withContext(Dispatchers.IO) { if (f.exists()) BitmapFactory.decodeFile(f.path)?.let(::TileIcon) else null }
                    ?.let { icons[t.id] = it }
            }
        }
        viewModelScope.launch { DownloadService.news.collect(::say) }
        forgetDeleted()
    }

    fun say(text: String, offer: Offer? = null) { forgetDeleted(); notice = text; this.offer = offer; noticeCount++ }

    fun chooseTheme(v: AppTheme) { theme = v; store.theme = v }
    fun chooseSize(v: TileSize) { tileSize = v; store.tileSize = v }
    fun chooseList(v: Boolean) { asList = v; store.asList = v }
    fun chooseTop(v: Boolean) { fromTop = v; store.fromTop = v }
    fun chooseLockAfter(v: Int) { lockAfter = v; store.lockAfter = v }

    fun setDesktop(tile: Tile) {
        val i = tiles.indexOfFirst { it.id == tile.id }
        if (i >= 0) { tiles[i] = tiles[i].copy(desktop = tile.desktop); store.tiles = tiles }
    }

    fun toggleFullScreen() { fullScreen = !fullScreen; store.fullScreen = fullScreen }

    fun save(tile: Tile, icon: Bitmap?) {
        val i = tiles.indexOfFirst { it.id == tile.id }
        val saved = if (i < 0) tile.copy(id = UUID.randomUUID().toString()) else tile
        val moved = i >= 0 && tiles[i].url != saved.url
        if (i < 0) tiles += saved else tiles[i] = saved
        store.tiles = tiles
        if (moved) online.remove(saved.id)
        if (icon != null) setIcon(saved.id, icon)
        else if (moved || i < 0) { dropIcon(saved.id); fetchIcon(saved) }
        viewModelScope.launch { check(saved) }
    }

    /** Deletes what belongs only to deleted pages, once there is no way back. */
    fun forgetDeleted() {
        val urls = store.deleted
        if (urls.isEmpty()) return
        val others = tiles.mapNotNull { hostOf(it.url) }
        urls.filter { hostOf(it) !in others }.forEach { url ->
            hostOf(url)?.let(store::forgetHost)
            forgetSite(getApplication(), url, others)
        }
        store.deleted = emptySet()
    }

    /** Gone at once, and back again with "Undo". Its sign-in and page data go when the offer is over. */
    fun delete(tile: Tile) {
        val at = tiles.indexOfFirst { it.id == tile.id }
        if (at < 0) return
        val icon = icons[tile.id]?.bitmap
        tiles.removeAt(at)
        store.tiles = tiles
        dropIcon(tile.id)
        val app = getApplication<Application>()
        say(app.getString(R.string.removed, tile.name), Offer(app.getString(R.string.undo)) {
            tiles.add(at.coerceAtMost(tiles.size), tile)
            store.tiles = tiles
            icon?.let { setIcon(tile.id, it) }
        })
        store.deleted += tile.url
    }

    fun move(from: Int, to: Int) {
        if (from == to || from !in tiles.indices || to !in tiles.indices) return
        tiles.add(to, tiles.removeAt(from))
        store.tiles = tiles
    }

    private fun dropIcon(id: String) { icons.remove(id); store.iconFile(id).delete() }

    private fun setIcon(id: String, bitmap: Bitmap) {
        icons[id] = TileIcon(bitmap)
        viewModelScope.launch(Dispatchers.IO) {
            store.iconFile(id).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private val iconJobs = mutableMapOf<String, Job>()

    /** One search at a time for each page. */
    fun fetchIcon(tile: Tile) {
        iconJobs.remove(tile.id)?.cancel()
        iconJobs[tile.id] = viewModelScope.launch {
            reader.read(tile.url).icon?.let { bmp -> if (tiles.any { it.id == tile.id }) setIcon(tile.id, bmp) }
        }
    }

    fun isFetchingIcon(id: String) = iconJobs[id]?.isActive == true

    /** Nobody is looking any more. The next visit tries again. */
    fun stopIcons() { iconJobs.values.forEach { it.cancel() }; iconJobs.clear() }

    /** A question from an open page. If too many are waiting already, the answer is "no": a page could ask without end. */
    fun ask(
        title: String, body: String, yes: String, no: String?, detail: String? = null, fields: List<Ask.Field> = emptyList(),
        risky: Boolean = false, onResult: (yes: Boolean, values: List<String>) -> Unit,
    ) {
        if (asks.size < MAX_ASKS) asks += Ask(title, body, yes, no, detail, fields, risky, onResult) else onResult(false, fields.map { it.value })
    }

    fun refreshIcons() {
        say(getApplication<Application>().getString(R.string.refreshing_icons))
        tiles.toList().forEach(::fetchIcon)
    }

    suspend fun checkAll() {
        refreshNetwork()
        coroutineScope { tiles.toList().map { async { check(it) } }.awaitAll() }
    }

    private suspend fun check(tile: Tile) {
        val up = answers(tile.url)
        if (tiles.any { it.id == tile.id && it.url == tile.url }) online[tile.id] = up
    }

    fun refreshNetwork() {
        atHome = network() == Net.Local
        localAllowed = Build.VERSION.SDK_INT < 37 || getApplication<Application>()
            .checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED
    }

    enum class UpdateState { Idle, Checking, Current, Failed }

    fun chooseUpdateChecks(on: Boolean) { updateChecks = on; store.updateChecks = on; updateState = UpdateState.Idle }

    /** True if a check was due and found a newer version. */
    suspend fun checkForUpdateIfDue(): Boolean =
        updateChecks && updateCheckDue(store.updateCheckedAt, System.currentTimeMillis()) && checkForUpdate()

    suspend fun checkForUpdate(): Boolean {
        if (!updateChecks || updateState == UpdateState.Checking) return false
        updateState = UpdateState.Checking
        // Failed ones count too, so that a phone without a connection doesn't ask over and over.
        store.updateCheckedAt = System.currentTimeMillis()
        var end = UpdateState.Idle
        try {
            store.newestSeen = newestRelease(BuildConfig.VERSION_NAME)
            update = Version.newer(BuildConfig.VERSION_NAME, store.newestSeen)
            end = UpdateState.Current
        } catch (_: IOException) { end = UpdateState.Failed
        } catch (_: JSONException) { end = UpdateState.Failed
        } finally { updateState = end }
        return end == UpdateState.Current && update != null
    }

    enum class Net { None, Mobile, Local }

    fun network(): Net {
        val cm = getApplication<Application>().getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return Net.None
        val local = listOf(NetworkCapabilities.TRANSPORT_WIFI, NetworkCapabilities.TRANSPORT_ETHERNET, NetworkCapabilities.TRANSPORT_VPN)
        return if (local.any(caps::hasTransport)) Net.Local else Net.Mobile
    }

    /** On the home network, or the host of one of the user's own tiles. Only those may bring their own certificate. */
    fun isOwn(url: String): Boolean {
        val host = hostOf(url) ?: return false
        return isLocalHost(host) || tiles.any { hostOf(it.url) == host }
    }
}
