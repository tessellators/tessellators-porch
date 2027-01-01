package io.github.tessellators.tiler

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

    /** The app only links to them, but their terms ask that they come with every copy. */
    @Test fun carriesTheLicenceTexts() = assertEquals(
        setOf("LICENSE", "THIRD_PARTY_NOTICES.md", "Inter-OFL-1.1.txt", "Lucide-ISC.txt"),
        RuntimeEnvironment.getApplication().assets.list("licences")!!.toSet(),
    )

    @Test fun addressesAreFixed() = assertEquals(
        listOf(
            "https://github.com/tessellators/tessellators-porch",
            "https://github.com/tessellators/tessellators-porch/releases",
            "https://github.com/tessellators/tessellators-porch/blob/main/PRIVACY.md",
            "https://github.com/tessellators/tessellators-porch/blob/main/LICENSE",
            "https://github.com/tessellators/tessellators-porch/issues",
            "https://github.com/tessellators/tessellators-porch/blob/main/THIRD_PARTY_NOTICES.md",
        ),
        ProjectLink.entries.map { it.address },
    )
}
