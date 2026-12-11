package com.lhacenmed.sona.core.designsystem.theme

import android.graphics.Bitmap
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.scale
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score
import kotlin.math.roundToInt
import com.lhacenmed.sona.core.designsystem.theme.palette.ThemeSeedPalette
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.ktx.toHct

/**
 * The seed a scheme is grown from where there is nothing else to grow it from: no wallpaper colours
 * before Android 12, and no cover. ArchiveTune's default palette's colour.
 */
val DefaultThemeColor = Color(0xFFED5564)

private fun Int.toComposeColor(): Color = Color(this.toLong() and 0xFFFFFFFFL)

/** The longest side a cover is read at for its colour: plenty to tell its colours apart, and quick to read. */
private const val SeedSampleSize = 128

/** How many colours a cover is first narrowed to, before they are weighed against each other. */
private const val SeedQuantizeColors = 128

/**
 * The colour that stands for this bitmap - a cover, as a theme is grown from it - the way Android picks a wallpaper's:
 * its pixels narrowed to their main colours, each weighed by how much of the image its hue fills and by how colourful it
 * is, so the colour that makes up the cover wins over a small vivid one - the green ground of a cover, not the red of
 * one detail. Greys and colours filling almost none of it are passed over; with nothing else, [DefaultThemeColor].
 *
 * The bitmap must be a software (non-hardware) bitmap so its pixels can be read.
 */
fun Bitmap.extractThemeColor(): Color {
    val scale = SeedSampleSize.toFloat() / maxOf(width, height)
    val sample = if (scale < 1f) this.scale((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1)) else this
    val pixels = IntArray(sample.width * sample.height).also { sample.getPixels(it, 0, sample.width, 0, 0, sample.width, sample.height) }
    val populations = QuantizerCelebi.quantize(pixels, SeedQuantizeColors)
    return Score.score(populations, desired = 1, fallbackColorArgb = DefaultThemeColor.toArgb(), filter = true).first().toComposeColor()
}

/**
 * Picks a [PaletteStyle] based on the seed color's HCT chroma, matching the reference
 * implementation: low-chroma (near-gray) seeds get a calmer style so the resulting scheme
 * doesn't look artificially saturated.
 */
private fun paletteStyleFor(seedColor: Color): PaletteStyle {
    val chroma = seedColor.toHct().chroma
    return when {
        chroma < 4.0 -> PaletteStyle.Monochrome
        chroma < 12.0 -> PaletteStyle.Neutral
        else -> PaletteStyle.TonalSpot
    }
}

/**
 * Builds a full Material3 [ColorScheme] from a single seed color using materialkolor's HCT-based
 * dynamic color scheme generation, with the [PaletteStyle] chosen from the seed's chroma.
 */
fun materialKolorDynamicColorScheme(seedColor: Color, isDark: Boolean): ColorScheme =
    dynamicColorScheme(
        seedColor = seedColor,
        isDark = isDark,
        contrastLevel = 0.0,
        style = paletteStyleFor(seedColor),
    )

/**
 * A [ColorScheme] grown from a palette's four seeds, each role from its own - ArchiveTune's
 * `mergedSeedColorScheme`: primary, secondary and tertiary are each seed's own primary tones, and every
 * surface is the neutral seed's.
 */
fun paletteColorScheme(seeds: ThemeSeedPalette, isDark: Boolean): ColorScheme {
    val primary = materialKolorDynamicColorScheme(seeds.primary, isDark)
    val secondary = materialKolorDynamicColorScheme(seeds.secondary, isDark)
    val tertiary = materialKolorDynamicColorScheme(seeds.tertiary, isDark)
    val neutral = materialKolorDynamicColorScheme(seeds.neutral, isDark)
    return primary.copy(
        secondary = secondary.primary,
        onSecondary = secondary.onPrimary,
        secondaryContainer = secondary.primaryContainer,
        onSecondaryContainer = secondary.onPrimaryContainer,
        tertiary = tertiary.primary,
        onTertiary = tertiary.onPrimary,
        tertiaryContainer = tertiary.primaryContainer,
        onTertiaryContainer = tertiary.onPrimaryContainer,
        background = neutral.background,
        onBackground = neutral.onBackground,
        surface = neutral.surface,
        onSurface = neutral.onSurface,
        surfaceVariant = neutral.surfaceVariant,
        onSurfaceVariant = neutral.onSurfaceVariant,
        inverseSurface = neutral.inverseSurface,
        inverseOnSurface = neutral.inverseOnSurface,
        surfaceBright = neutral.surfaceBright,
        surfaceDim = neutral.surfaceDim,
        surfaceContainer = neutral.surfaceContainer,
        surfaceContainerLow = neutral.surfaceContainerLow,
        surfaceContainerLowest = neutral.surfaceContainerLowest,
        surfaceContainerHigh = neutral.surfaceContainerHigh,
        surfaceContainerHighest = neutral.surfaceContainerHighest,
        outline = neutral.outline,
        outlineVariant = neutral.outlineVariant,
        scrim = neutral.scrim,
    )
}
