package app.porch

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AboutTest {
    @Test fun saysThatItIsOpenAndFree() =
        assertEquals("Open source. Free for everyone.", RuntimeEnvironment.getApplication().getString(R.string.about_open_source))

    @Test fun addressesAreFixed() = assertEquals(
        listOf(
            "https://github.com/tessellators/tessellators-porch",
            "https://github.com/tessellators/tessellators-porch/releases",
            "https://github.com/tessellators/tessellators-porch/blob/main/PRIVACY.md",
            "https://github.com/tessellators/tessellators-porch/blob/main/LICENSE",
            "https://github.com/tessellators/tessellators-porch/issues",
        ),
        ProjectLink.entries.map { it.address },
    )
}
