package io.github.tessellators.tiler

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastTest {
    @Test fun addressesStayReadableOnEveryLitTile() {
        for ((name, colors) in mapOf("light" to LightColors, "dark" to DarkColors)) {
            val text = colors.onSurfaceVariant
            var worst = 21f
            for (hue in 0 until 360 step 5) for (s in 0..10) for (v in 0..10) {
                val lit = litWall(colors.surfaceContainer, Color.hsv(hue.toFloat(), s / 10f, v / 10f), text)
                // Also on the way there, while the tile lights up.
                for (glow in 0..4) worst = minOf(worst, contrast(lerp(colors.surfaceContainer, lit, glow / 4f), text))
            }
            assertTrue("$name: $worst", worst >= 4.5f)
        }
    }

    /** The strong blue that dropped to 4.2:1, still clearly lit. */
    @Test fun aBlueTileStillGlows() {
        val lit = litWall(LightColors.surfaceContainer, Color(0xFF0000FF), LightColors.onSurfaceVariant)
        assertTrue(contrast(lit, LightColors.surfaceContainer) > 1.15f)
    }
}
