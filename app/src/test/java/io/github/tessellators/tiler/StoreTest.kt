package io.github.tessellators.tiler

import android.content.Context
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StoreTest {
    private val context = RuntimeEnvironment.getApplication()
    private val prefs = context.getSharedPreferences("porch", Context.MODE_PRIVATE)
    private var now = 1_000_000L
    private var boots = 7
    private val wait = PinWait(prefs, { now }, { boots })

    @Before fun clear() { prefs.edit().clear().commit() }

    private fun fail(times: Int) = prefs.edit().putInt("pinFails", times).also { wait.start(it, times) }.commit()

    @Test fun waitsInTimeSinceTheStart() {
        assertEquals(0, wait.left())
        fail(6)
        assertEquals(60_000, wait.left())
        now += 59_000; assertEquals(1000, wait.left())
        now += 1000; assertEquals(0, wait.left())
    }

    @Test fun aRestartBeginsTheWaitAgain() {
        fail(5)
        now = 20_000; boots++
        assertEquals(30_000, wait.left())
        now += 10_000; assertEquals(20_000, wait.left())
        now += 20_000; assertEquals(0, wait.left())
        // A wait that was over stays over.
        boots++; assertEquals(0, wait.left())
    }

    @Test fun aWaitFromAnOlderVersionStartsOver() {
        prefs.edit().putInt("pinFails", 7).putLong("pinWait", 1).commit()
        assertEquals(120_000, wait.left())
        now += 120_000; assertEquals(0, wait.left())
    }

    @Test fun dropsSignInsWithoutAPort() {
        val exact = "login|" + authKey("http://nas:8080", "Area")
        prefs.edit().putString("login|auth|nas|Area", "x").putString(exact, "x").putString("login|https://nas:8123", "x").commit()
        Store(context)
        assertEquals(setOf(exact, "login|https://nas:8123"), prefs.all.keys)
    }

    @Test fun forgetsOneHostOnly() {
        val stay = setOf("login|https://pi:1", "cert|pi:443", "cert|nas.example.com:443", "valid|pi:443", "tiles")
        prefs.edit().apply { (stay + setOf("login|https://nas:8123", "login|" + authKey("http://nas:80", "A"), "cert|nas:8006", "valid|nas:443")).forEach { putString(it, "x") } }.commit()
        Store(context).forgetHost("nas")
        assertEquals(stay, prefs.all.keys)
    }

    @Test fun aValidCertificateReplacesAnAcceptedOne() {
        val store = Store(context)
        store.trustCert("nas:443", "AA"); store.trustCert("nas:8006", "BB")
        store.sawValid("nas:443")
        assertTrue(store.wasValid("nas:443")); assertNull(store.trustedCert("nas:443"))
        assertFalse(store.wasValid("nas:8006")); assertEquals("BB", store.trustedCert("nas:8006"))
        store.forgetCerts()
        assertFalse(store.wasValid("nas:443")); assertNull(store.trustedCert("nas:8006"))
    }

    @Test fun aDeletedPageIsForgottenOnceUndoIsGone() {
        val model = Model(context)
        fun page(id: String, url: String) = Tile(id, id, url).also { model.tiles += it }
        fun known() = prefs.contains("cert|nas:443")
        prefs.edit().putString("cert|nas:443", "x").commit()

        val first = page("1", "http://nas:81")
        model.delete(first)
        assertTrue("Undo is still there", known())
        model.offer!!.run(); model.forgetDeleted()
        assertTrue("Undone", known())

        page("2", "http://nas:82")
        model.delete(first); model.forgetDeleted()
        assertTrue("Another page uses the host", known())

        model.delete(model.tiles.single()); model.forgetDeleted()
        assertFalse(known())
        assertEquals(emptySet<String>(), model.store.deleted)
    }
}
