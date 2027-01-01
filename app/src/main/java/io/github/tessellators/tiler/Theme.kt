package io.github.tessellators.tiler

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The tile colours of the mark, shared by all Tessellators products. */
object Prism {
    val Violet = Color(0xFF8B6CFF)
    val Pink = Color(0xFFFF5FA2)
    val Gold = Color(0xFFFFC94D)
    val Ink = Color(0xFF1D1830)
}

internal val LightColors = lightColorScheme(
    primary = Color(0xFF6544D8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE6DEFF),
    onPrimaryContainer = Color(0xFF21105E),
    secondary = Color(0xFF5D5476),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE5DEF8),
    onSecondaryContainer = Color(0xFF241B3D),
    tertiary = Color(0xFFB4276B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFD9E7),
    onTertiaryContainer = Color(0xFF3E0420),
    background = Color(0xFFF4F3F8),
    onBackground = Color(0xFF15151F),
    surface = Color(0xFFF4F3F8),
    onSurface = Color(0xFF15151F),
    surfaceVariant = Color(0xFFE4E0EE),
    onSurfaceVariant = Color(0xFF544F63),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFDFCFF),
    surfaceContainer = Color(0xFFEFEDF6),
    surfaceContainerHigh = Color(0xFFE9E6F2),
    surfaceContainerHighest = Color(0xFFE2DEED),
    inverseSurface = Color(0xFF2B2738),
    inverseOnSurface = Color(0xFFF4F1FB),
    inversePrimary = Color(0xFFBBA8FF),
    outline = Color(0xFF7C768C),
    outlineVariant = Color(0xFFD0CBDD),
    error = Color(0xFFB91F39),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDADD),
    onErrorContainer = Color(0xFF410009),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFFBBA8FF),
    onPrimary = Color(0xFF26145F),
    primaryContainer = Color(0xFF47349B),
    onPrimaryContainer = Color(0xFFE9E1FF),
    secondary = Color(0xFFCBC3E3),
    onSecondary = Color(0xFF332B49),
    secondaryContainer = Color(0xFF372F50),
    onSecondaryContainer = Color(0xFFE9E2FC),
    tertiary = Color(0xFFFF9CC4),
    onTertiary = Color(0xFF5A0E33),
    tertiaryContainer = Color(0xFF6D1D45),
    onTertiaryContainer = Color(0xFFFFD9E7),
    background = Color(0xFF0B0A12),
    onBackground = Color(0xFFF3F1FA),
    surface = Color(0xFF0F0D17),
    onSurface = Color(0xFFF3F1FA),
    surfaceVariant = Color(0xFF2A2639),
    onSurfaceVariant = Color(0xFFC1BBD2),
    surfaceContainerLowest = Color(0xFF07070B),
    surfaceContainerLow = Color(0xFF14121E),
    surfaceContainer = Color(0xFF1A1726),
    surfaceContainerHigh = Color(0xFF231F32),
    surfaceContainerHighest = Color(0xFF2D283E),
    inverseSurface = Color(0xFFE9E5F4),
    inverseOnSurface = Color(0xFF262233),
    inversePrimary = Color(0xFF6544D8),
    outline = Color(0xFF8E87A3),
    outlineVariant = Color(0xFF3A354B),
    error = Color(0xFFFF8E9B),
    onError = Color(0xFF5C0012),
    errorContainer = Color(0xFF7A1426),
    onErrorContainer = Color(0xFFFFDADD),
)

@OptIn(ExperimentalTextApi::class)
private fun inter(weight: Int) = Font(
    R.font.inter, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/** As in Player. Scripts it does not cover fall back to the system font. */
private val Inter = FontFamily(inter(400), inter(500), inter(600), inter(700))

/** The Material type scale in Inter, nothing below 14 sp. */
private val AppTypography: Typography = Typography().run {
    fun TextStyle.app(weight: FontWeight? = fontWeight) = copy(
        fontFamily = Inter,
        fontWeight = weight,
        letterSpacing = 0.sp,
        fontSize = if (fontSize.value < 14f) 14.sp else fontSize,
        lineHeight = if (fontSize.value < 14f) 20.sp else lineHeight,
    )
    Typography(
        displayLarge = displayLarge.app(),
        displayMedium = displayMedium.app(),
        displaySmall = displaySmall.app(),
        headlineLarge = headlineLarge.app(FontWeight.SemiBold),
        headlineMedium = headlineMedium.app(FontWeight.SemiBold),
        headlineSmall = headlineSmall.app(FontWeight.SemiBold),
        titleLarge = titleLarge.app(FontWeight.SemiBold),
        titleMedium = titleMedium.app(),
        titleSmall = titleSmall.app(FontWeight.SemiBold),
        bodyLarge = bodyLarge.app(),
        bodyMedium = bodyMedium.app(),
        bodySmall = bodySmall.app(),
        labelLarge = labelLarge.app(),
        labelMedium = labelMedium.app(),
        labelSmall = labelSmall.app(),
    )
}

/** Corners are 8, 12, 16, 24, 28 or fully round. Material's smallest, 4, is used by messages and text fields. */
private val AppShapes = Shapes(extraSmall = RoundedCornerShape(8.dp))

/** Follows the app theme, which can differ from the system's that drawable-night follows. */
val darkSurface: Boolean @Composable get() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

@Composable
fun TilerTheme(dark: Boolean, content: @Composable () -> Unit) {
    val colors = if (dark) DarkColors else LightColors
    MaterialTheme(colorScheme = colors, typography = AppTypography, shapes = AppShapes) {
        // Without a Surface around it, text would be black in the dark theme too.
        CompositionLocalProvider(LocalContentColor provides colors.onBackground, content = content)
    }
}

/** How well two colours can be told apart, from 1 to 21, as WCAG defines it. */
fun contrast(a: Color, b: Color): Float {
    val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
    return (light + 0.05f) / (dark + 0.05f)
}

/** The lit end of a tile: [wall] with as much of [accent] as [text] on it can take and stay readable. */
fun litWall(wall: Color, accent: Color, text: Color): Color =
    (22 downTo 0).firstNotNullOfOrNull { part -> lerp(wall, accent, part / 100f).takeIf { contrast(it, text) >= 4.6f } } ?: wall

/** The house cut into tiles. */
@Composable
fun BrandMark(size: Dp, modifier: Modifier = Modifier) =
    Image(painterResource(if (darkSurface) R.drawable.ic_mark_dark else R.drawable.ic_mark_light), null, modifier.size(size))

/** A soft glow at the top of the app's own screens, never behind a page. */
fun Modifier.prismGlow(dark: Boolean): Modifier = drawBehind {
    val strength = if (dark) 0.20f else 0.13f
    fun glow(color: Color, x: Float, y: Float, radius: Float, alpha: Float) = drawRect(
        Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), Offset(size.width * x, y), size.width * radius)
    )
    glow(Prism.Violet, 0.1f, 0f, 0.95f, strength)
    glow(Prism.Pink, 0.95f, size.width * 0.05f, 0.75f, strength * 0.7f)
}

/** The shared durations. */
object Motion {
    const val FAST = 120
    const val BASE = 180
    const val SLOW = 350
}
