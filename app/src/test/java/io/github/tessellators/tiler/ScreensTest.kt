package io.github.tessellators.tiler

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** Draws every screen into build/screens, for a look without a phone. Fails if one of them can't be drawn. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h923dp-420dpi")
class ScreensTest {
    // Name and, if there is a folder with icons, the file in it.
    private val sites = listOf(
        "Home Assistant", "Music Assistant", "Grafana", "Immich", "Jellyfin", "Proxmox", "Pi-hole", "Uptime Kuma", "Node-RED",
        "Portainer", "Paperless", "Synology", "Frigate", "ESPHome", "Zigbee2MQTT", "UniFi", "Vaultwarden", "Homebridge",
    )
    private val files = mapOf("Paperless" to "paperless-ngx")

    private fun ComponentActivity.shot(name: String) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1500))
        val v = window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File("build/screens").mkdirs()
        File("build/screens/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun draw(run: String, theme: AppTheme, all: Boolean) {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val m = ViewModelProvider(a)[Model::class.java]
        assertFalse(m.locked)
        fun shot(name: String) = a.shot("$run-$name")
        m.chooseTheme(theme)
        m.localAllowed = true; m.atHome = true
        m.tiles.clear()
        if (all) shot("empty")
        sites.forEachIndexed { i, name ->
            val t = Tile("$i", name, if (i == 2) "https://grafana.example.com" else "http://192.168.0.20:${8100 + i}")
            m.tiles += t
            val file = files[name] ?: name.lowercase().replace(' ', '-')
            System.getProperty("icons")?.let { File(it, "$file.png") }?.takeIf { it.exists() }
                ?.let { m.icons[t.id] = TileIcon(BitmapFactory.decodeFile(it.path)) }
            m.online[t.id] = i != 6 && i != 12
        }
        shot("tiles")
        m.chooseList(true); shot("list"); m.chooseList(false)
        if (all) {
            TileSize.entries.forEach { m.chooseSize(it); shot("size-${it.ordinal + 1}") }
            m.chooseSize(TileSize.Medium)
            m.chooseTop(true); shot("from-top"); m.chooseTop(false)
        }
        m.lockOn = true
        m.settingsOpen = true; shot("settings")
        m.settingsOpen = false
        m.pinTask = PinTask.TurnOn; shot("pin"); m.pinTask = null
        m.editing = m.tiles[2]; shot("edit"); m.editing = null
        m.asks += Ask(
            a.getString(R.string.trust_title, "proxmox.lan"), a.getString(R.string.trust_body), a.getString(R.string.trust), a.getString(R.string.dont_trust),
            detail = a.getString(R.string.certificate_details, "CN=proxmox.lan", "25 Dec 2027", List(32) { "A%X".format(it % 16) }.joinToString(":")),
        ) { _, _ -> }
        shot("certificate"); m.asks.clear()
        m.asks += Ask(
            a.getString(R.string.trust_warn_title, "ha.example.com"), a.getString(R.string.trust_warn_body), a.getString(R.string.trust_anyway), a.getString(R.string.dont_trust), risky = true,
            detail = a.getString(R.string.certificate_details, "CN=ha.example.com", "25 Dec 2027", List(32) { "A%X".format(it % 16) }.joinToString(":")),
        ) { _, _ -> }
        shot("certificate-warning"); m.asks.clear()
        m.delete(m.tiles[5]); shot("deleted")
        a.setContent {
            PorchTheme(theme == AppTheme.Dark) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLow)) { Column { AboutRows({}) } }
            }
        }
        shot("about")
        a.setContent {
            PorchTheme(theme == AppTheme.Dark) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    TroubleView(m, m.tiles[2], Trouble.Away, {}, {}, {})
                    PageControls(0.8f, {}, "http://192.168.0.20:3000", false, true, {}, {}, {}, {}, {}, {}, startOpen = true)
                }
            }
        }
        shot("page")
    }

    @Test fun dark() = draw("dark", AppTheme.Dark, all = true)

    @Test fun light() = draw("light", AppTheme.Light, all = false)

    @Test @Config(fontScale = 2f) fun largeText() = draw("large-text", AppTheme.Dark, all = false)
}
