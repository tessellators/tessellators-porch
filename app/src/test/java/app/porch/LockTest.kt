package app.porch

import android.content.Context
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h923dp-420dpi")
class LockTest {
    private lateinit var app: ActivityController<MainActivity>
    private val model get() = ViewModelProvider(app.get())[Model::class.java]

    @Before fun start() {
        // A PIN that nobody can enter, because the key store is missing here. Locks after 5 minutes.
        RuntimeEnvironment.getApplication().getSharedPreferences("porch", Context.MODE_PRIVATE).edit().clear()
            .putString("pin", "x").putString("pinSalt", "x").putInt("pinLength", 4).putInt("lockAfter", 5).commit()
        app = Robolectric.buildActivity(MainActivity::class.java).setup()
        assertTrue("A fresh start", model.locked)
        model.locked = false
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1000))

    /** What Android does when a setting changes that the activity doesn't handle itself. */
    private fun awayAndMadeAnew(minutes: Long) {
        app.pause().stop()
        ShadowSystemClock.advanceBy(Duration.ofMinutes(minutes))
        val before = app.get()
        app.recreate()
        assertNotSame(before, app.get())
        app.start().resume()
        idle()
    }

    @Test fun locksAfterTheTimeAlsoWhenMadeAnew() { awayAndMadeAnew(6); assertTrue(model.locked) }

    @Test fun staysOpenWithinTheTimeWhenMadeAnew() { awayAndMadeAnew(3); assertFalse(model.locked) }

    @Test fun locksWhenNobodyKnowsHowLong() {
        app.pause().stop()
        model.leftAt = null
        app.recreate()
        assertTrue(model.locked)
    }
}
