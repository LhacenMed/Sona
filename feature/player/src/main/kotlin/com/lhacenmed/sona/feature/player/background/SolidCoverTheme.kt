package com.lhacenmed.sona.feature.player.background

import androidx.compose.animation.animateColorAsState
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import android.app.Activity
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.animation.core.tween
import androidx.palette.graphics.Palette
import com.materialkolor.ktx.toColor
import com.materialkolor.ktx.toHct
import kotlin.math.max
import kotlin.math.min

/** The tone the ground's colour is told light or dark by - Material's middle. */
private const val MiddleTone = 50.0

/** How dark the ink is kept over a light ground, and how light over a dark one, so it reads as text does. */
private const val InkToneOverLight = 25.0
private const val InkToneOverDark = 85.0

/** How long the player takes from one cover's colours to the next's - as long as the other styles' crossfade. */
private const val SolidCrossfadeMillis = 1000

/**
 * A cover's two colours, as Lark Player paints its player in them: the cover's light colour and its dark one - each the
 * more of the cover of its kind - the one covering more of the cover the [ground], under everything as it is, and the
 * other the [ink], for text and controls. Near-black and near-white do not count as colours, so a dark cover lit by
 * a white moon is light. The ink is kept dark enough or light enough to read over the ground.
 */
@Immutable
internal class SolidCoverColors(val ground: Color, val ink: Color) {
    companion object {
        /** [palette]'s two colours - null for a cover with no colour to speak of, which is then left to the theme. */
        fun of(palette: Palette): SolidCoverColors? {
            val light = listOfNotNull(palette.lightVibrantSwatch, palette.lightMutedSwatch).maxByOrNull { it.population }
            val dark = listOfNotNull(palette.darkVibrantSwatch, palette.darkMutedSwatch).maxByOrNull { it.population }
            val groundSwatch =
                when {
                    light != null && dark != null -> if (light.population >= dark.population) light else dark
                    else -> light ?: dark ?: palette.dominantSwatch ?: return null
                }
            val ground = Color(groundSwatch.rgb)
            val groundLuminance = ground.luminance()
            // The other of the two - or, with only one, whichever of the cover's colours stands out most from it.
            val inkSwatch =
                (if (groundSwatch === light) dark else light)
                    ?: palette.swatches.maxByOrNull { contrast(Color(it.rgb).luminance(), groundLuminance) }
                    ?: groundSwatch
            val ink = Color(inkSwatch.rgb).toHct().let { hct ->
                val isGroundLight = ground.toHct().tone >= MiddleTone
                hct.withTone(if (isGroundLight) min(hct.tone, InkToneOverLight) else max(hct.tone, InkToneOverDark))
            }.toColor()
            return SolidCoverColors(ground, ink)
        }

        /** The WCAG contrast of two luminances. */
        private fun contrast(a: Float, b: Float): Float = (max(a, b) + 0.05f) / (min(a, b) + 0.05f)
    }
}

/**
 * [content] - the player and the mini player beneath it - in [coverArtUri]'s two colours, while [enabled]: every surface
 * the cover's ground, every text, icon and control its ink, so each part of the player, drawn in the theme, takes them
 * without knowing of them. From one cover to the next it glides; with no colours yet, or none, the theme stands as it is.
 *
 * While it [coversStatusBar], the status bar's icons read against the ground - dark over a light cover, light over a dark
 * one - and go back to the theme's once it does not.
 */
@Composable
internal fun SolidCoverTheme(coverArtUri: String?, enabled: Boolean, coversStatusBar: () -> Boolean, content: @Composable () -> Unit) {
    val colors = rememberSolidCoverColors(coverArtUri, enabled)
    if (!enabled || colors == null) {
        content()
        return
    }
    val isThemeLight = MaterialTheme.colorScheme.surface.luminance() >= 0.5f
    val isGroundLight = colors.ground.toHct().tone >= MiddleTone
    val isCovering by remember { derivedStateOf(coversStatusBar) }
    val view = LocalView.current
    DisposableEffect(view, isCovering, isGroundLight, isThemeLight) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = if (isCovering) isGroundLight else isThemeLight
        onDispose { controller?.isAppearanceLightStatusBars = isThemeLight }
    }
    val ground by animateColorAsState(colors.ground, tween(SolidCrossfadeMillis), label = "solidGround")
    val ink by animateColorAsState(colors.ink, tween(SolidCrossfadeMillis), label = "solidInk")
    MaterialTheme(colorScheme = MaterialTheme.colorScheme.solid(ground, ink), content = content)
}

/** This scheme with every surface [ground] - its containers a little toward [ink] - and every colour drawn on one [ink]. */
private fun ColorScheme.solid(ground: Color, ink: Color): ColorScheme {
    val toward = { fraction: Float -> lerp(ground, ink, fraction) }
    return copy(
        primary = ink,
        onPrimary = ground,
        primaryContainer = toward(0.16f),
        onPrimaryContainer = ink,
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
