package com.lhacenmed.sona.core.designsystem.theme

import android.graphics.Bitmap
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.scale
import androidx.palette.graphics.Palette
import com.materialkolor.ktx.toColor
import com.materialkolor.ktx.toHct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The longest side a cover is read at for its colours: plenty to tell its colours apart, and quick to read. */
private const val SAMPLE_SIZE = 128

/** How many colours a cover is first narrowed to, before they are weighed against each other. */
private const val QUANTIZE_COLORS = 128

/** How many colours Palette narrows a cover to, and the area it reads it at, for its light and dark colours. */
private const val PALETTE_COLOR_COUNT = 32
private const val PALETTE_BITMAP_AREA = 8000

/** The tone a colour is told light or dark by: Material's middle. */
private const val MIDDLE_TONE = 50.0

/** How dark the ink is kept over a light ground, and how light over a dark one, so it reads as text does. */
private const val INK_TONE_OVER_LIGHT = 25.0
private const val INK_TONE_OVER_DARK = 85.0

/**
 * What a cover gives the theme: its [seed], the colour that stands for it, which the tinted scheme grows from
 * ([ThemeColors.Seed]); and its own two colours, which [ThemeColors.Vivid] paints the app in - the [ground] under
 * everything and the [ink] for text and controls, both null for a cover with no colour to speak of.
 */
@Immutable
data class CoverColors(val seed: Color, val ground: Color?, val ink: Color?)

/**
 * This bitmap's [CoverColors].
 *
 * The seed is read the way Android reads a wallpaper's colour: the colour weighed highest by how much of the image its
 * hue fills and how colourful it is, so the green ground of a cover wins over the red of one detail; with no colour,
 * [DefaultThemeColor].
 *
 * The ground and ink are the cover's light colour and its dark one - each the more of the cover of its kind - the one
 * covering more of the cover the ground, and the other the ink. Near-black and near-white do not count as colours, so a
 * dark cover lit by a white moon is light. The ink is kept dark enough or light enough to read over the ground.
 *
 * The bitmap must be a software (non-hardware) bitmap so its pixels can be read.
 */
fun Bitmap.extractCoverColors(): CoverColors {
    val scale = SAMPLE_SIZE.toFloat() / maxOf(width, height)
    val sample = if (scale < 1f) this.scale((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1)) else this
    val pixels = IntArray(sample.width * sample.height).also { sample.getPixels(it, 0, sample.width, 0, 0, sample.width, sample.height) }
    val seed = Score.score(QuantizerCelebi.quantize(pixels, QUANTIZE_COLORS), desired = 1, fallbackColorArgb = DefaultThemeColor.toArgb(), filter = true).first()
    val palette = Palette.from(sample).maximumColorCount(PALETTE_COLOR_COUNT).resizeBitmapArea(PALETTE_BITMAP_AREA).generate()
    val (ground, ink) = palette.groundAndInk() ?: (null to null)
    return CoverColors(seed = Color(seed), ground = ground, ink = ink)
}

private fun Palette.groundAndInk(): Pair<Color, Color>? {
    val light = listOfNotNull(lightVibrantSwatch, lightMutedSwatch).maxByOrNull { it.population }
    val dark = listOfNotNull(darkVibrantSwatch, darkMutedSwatch).maxByOrNull { it.population }
    val groundSwatch = when {
        light != null && dark != null -> if (light.population >= dark.population) light else dark
        else -> light ?: dark ?: dominantSwatch ?: return null
    }
    val ground = Color(groundSwatch.rgb)
    val groundLuminance = ground.luminance()
    // The other of the two - or, with only one, whichever of the cover's colours stands out most from it.
    val inkSwatch = (if (groundSwatch === light) dark else light)
        ?: swatches.maxByOrNull { contrast(Color(it.rgb).luminance(), groundLuminance) }
        ?: groundSwatch
    val ink = Color(inkSwatch.rgb).toHct().let { hct ->
        val isGroundLight = ground.toHct().tone >= MIDDLE_TONE
        hct.withTone(if (isGroundLight) min(hct.tone, INK_TONE_OVER_LIGHT) else max(hct.tone, INK_TONE_OVER_DARK))
    }.toColor()
    return ground to ink
}

/** The WCAG contrast of two luminances. */
private fun contrast(a: Float, b: Float): Float = (max(a, b) + 0.05f) / (min(a, b) + 0.05f)

/**
 * The scheme [ThemeColors.Vivid] draws the app in, light or dark as the cover is rather than as the theme is: every
 * surface [ground] - its containers a little toward [ink] - and every colour drawn on one [ink]. [base] gives the roles
 * that keep their own meaning - the error colours and the scrim.
 */
fun vividColorScheme(ground: Color, ink: Color, base: ColorScheme): ColorScheme {
    val toward = { fraction: Float -> lerp(ground, ink, fraction) }
    return base.copy(
        primary = ink,
        onPrimary = ground,
        primaryContainer = toward(0.16f),
        onPrimaryContainer = ink,
        inversePrimary = ground,
        secondary = ink,
        onSecondary = ground,
        secondaryContainer = toward(0.16f),
        onSecondaryContainer = ink,
        tertiary = ink,
        onTertiary = ground,
        tertiaryContainer = toward(0.16f),
        onTertiaryContainer = ink,
        background = ground,
        onBackground = ink,
        surface = ground,
        onSurface = ink,
        surfaceVariant = toward(0.12f),
        onSurfaceVariant = toward(0.7f),
        surfaceTint = ink,
        inverseSurface = ink,
        inverseOnSurface = ground,
        surfaceBright = toward(0.08f),
        surfaceDim = ground,
        surfaceContainerLowest = ground,
        surfaceContainerLow = toward(0.04f),
        surfaceContainer = toward(0.08f),
        surfaceContainerHigh = toward(0.12f),
        surfaceContainerHighest = toward(0.16f),
        outline = toward(0.5f),
        outlineVariant = toward(0.25f),
    )
}
