package io.github.tessellators.tiler

import android.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What a page can hand over is limited in size, number and time. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class LimitsTest {
    private fun svg(inside: String) =
        """<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" viewBox="0 0 10 10">$inside</svg>""".toByteArray()

    private val red = """<rect width="10" height="10" fill="#f00"/>"""

    @Test fun drawsNormalIcons() {
        assertEquals(Color.RED, drawSvg(svg(red))!!.getPixel(96, 96))
        assertEquals(Color.RED, drawSvg(svg("""<defs><g id="a">$red</g></defs><use xlink:href="#a"/>"""))!!.getPixel(96, 96))
    }

    @Test fun refusesLargeOnes() = assertNull(drawSvg(svg(red + " ".repeat(300_000))))

    @Test(timeout = 20_000) fun stopsWhenShapesMultiply() {
        val levels = (1..40).joinToString("") { """<g id="a$it"><use xlink:href="#a${it - 1}"/><use xlink:href="#a${it - 1}"/></g>""" }
        val many = svg("""<defs><g id="a0">$red</g>$levels</defs><use xlink:href="#a40"/>""")
        assertThrows(IllegalStateException::class.java) { drawSvg(many) }
    }

    @Test(timeout = 20_000) fun stopsWhenAPatternIsTiny() {
        val tiny = svg("""<defs><pattern id="p" width="0.0001" height="0.0001" patternUnits="userSpaceOnUse">$red</pattern></defs><rect width="10" height="10" fill="url(#p)"/>""")
        assertThrows(IllegalStateException::class.java) { drawSvg(tiny) }
    }

    @Test fun stopsWhenNobodyWaits() {
        class Gone : RuntimeException()
        assertThrows(Gone::class.java) { drawSvg(svg(red)) { throw Gone() } }
    }

    @Test fun aPageCantPileUpQuestions() {
        val model = Model(RuntimeEnvironment.getApplication())
        var refused = 0
        repeat(50) { model.ask("Question $it", "", "Yes", "No", fields = listOf(Ask.Field("Name"), Ask.Field("Password"))) { yes, (_, _) -> if (!yes) refused++ } }
        assertEquals(MAX_ASKS, model.asks.size)
        assertEquals(50 - MAX_ASKS, refused)
    }
}
