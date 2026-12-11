package com.lhacenmed.sona.feature.player.background

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.datastore.MiniPlayerBackgroundStyle
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass

/** Whether glass can be drawn here: from Android 12, where the screen beneath can be blurred live. */
val isGlassBackgroundSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** Whether glass bends light at its edges, drawn by a shader - from Android 13; before it, it is frosted. */
private val isShaderGlassSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** Whether [this] draws the screen beneath the mini player, and so needs it to be a [HazeState]'s source. */
val MiniPlayerBackgroundStyle.seesThrough: Boolean
    get() = this == MiniPlayerBackgroundStyle.ACRYLIC || this == MiniPlayerBackgroundStyle.BLUR || this == MiniPlayerBackgroundStyle.GLASS

/** Whether [this] is drawn from the cover's colours. */
internal val MiniPlayerBackgroundStyle.isFromCover: Boolean
    get() = this == MiniPlayerBackgroundStyle.GRADIENT || this == MiniPlayerBackgroundStyle.GLOW

/**
 * What the mini player is drawn over - ArchiveTune's `MiniPlayerBackground`, with its `FloatingBarBlurBackground` and
 * `FloatingBarGlassBackground`. The cover's styles are drawn from [palette] - none, while there are no cover colours to
 * draw from, draws the theme's surface; the rest from the screen beneath, through [hazeState].
 */
@Composable
internal fun MiniPlayerBackground(
    style: MiniPlayerBackgroundStyle,
    palette: MiniPlayerBackgroundPalette?,
    hazeState: HazeState,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
) {
    when {
        style.isFromCover && palette == null || style == MiniPlayerBackgroundStyle.FOLLOW_THEME ->
            Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh))

        style == MiniPlayerBackgroundStyle.ACRYLIC || style == MiniPlayerBackgroundStyle.BLUR ->
            BlurBackground(hazeState = hazeState, isAcrylic = style == MiniPlayerBackgroundStyle.ACRYLIC, modifier = modifier)

        style == MiniPlayerBackgroundStyle.GLASS -> GlassBackground(hazeState = hazeState, shape = shape, modifier = modifier)

        style == MiniPlayerBackgroundStyle.GRADIENT -> {
            val colors = requireNotNull(palette)
            Box(modifier = modifier.background(Color.Black)) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colorStops =
                                        arrayOf(
                                            0f to colors.first.copy(alpha = 0.95f),
                                            0.52f to colors.second.copy(alpha = 0.82f),
                                            1f to colors.third.copy(alpha = 0.72f),
                                        ),
                                ),
                            ),
                )
                Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)))
            }
        }

        else -> {
            val colors = requireNotNull(palette)
            Box(
                modifier =
                    modifier.drawWithCache {
                        val width = size.width
                        val height = size.height
                        val startGlow =
                            Brush.radialGradient(
                                colors = listOf(colors.first.copy(alpha = 0.82f), colors.first.copy(alpha = 0.38f), Color.Transparent),
                                center = Offset(width * 0.12f, height * 0.42f),
                                radius = width * 0.72f,
                            )
                        val endGlow =
                            Brush.radialGradient(
                                colors = listOf(colors.second.copy(alpha = 0.78f), colors.second.copy(alpha = 0.34f), Color.Transparent),
                                center = Offset(width * 0.88f, height * 0.58f),
                                radius = width * 0.72f,
                            )
                        val topGlow =
                            Brush.radialGradient(
                                colors = listOf(colors.third.copy(alpha = 0.58f), Color.Transparent),
                                center = Offset(width * 0.52f, height * 0.05f),
                                radius = width * 0.54f,
                            )
                        val bottomGlow =
                            Brush.radialGradient(
                                colors = listOf(colors.fourth.copy(alpha = 0.46f), Color.Transparent),
                                center = Offset(width * 0.46f, height * 1.05f),
                                radius = width * 0.54f,
                            )
                        onDrawBehind {
                            drawRect(Color.Black)
                            drawRect(startGlow)
                            drawRect(endGlow)
                            drawRect(topGlow)
                            drawRect(bottomGlow)
                            drawRect(Color.Black.copy(alpha = 0.24f))
                        }
                    },
            )
        }
    }
}

/** The screen beneath, blurred - lightly, or deep and grained as acrylic - and veiled in the mini player's surface. */
@Composable
private fun BlurBackground(hazeState: HazeState, isAcrylic: Boolean, modifier: Modifier) {
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val hazeInput = remember(hazeState) { HazeInput.Sources(hazeState) }
    val blurStyle =
        remember(isAcrylic, surfaceColor) {
            HazeBlurStyle {
                backgroundColor(surfaceColor)
                blurRadius(if (isAcrylic) 32.dp else 8.dp)
                noiseFactor(if (isAcrylic) 0.12f else 0f)
                colorEffects(listOf(HazeColorEffect.tint(surfaceColor.copy(alpha = if (isAcrylic) 0.72f else 0.62f))))
                fallbackColorEffect(HazeColorEffect.tint(surfaceColor))
            }
        }
    Box(modifier = modifier.hazeBlur(input = hazeInput, style = blurStyle, expandLayerBounds = true))
}

/**
 * The screen beneath through glass: bent at its edges and catching the light, drawn by a shader from Android 13; frosted,
 * with a rim of light, on Android 12; before it, blurred.
 */
@OptIn(ExperimentalHazeApi::class)
@Composable
private fun GlassBackground(hazeState: HazeState, shape: RoundedCornerShape, modifier: Modifier) {
    if (!isGlassBackgroundSupported) {
        BlurBackground(hazeState = hazeState, isAcrylic = false, modifier = modifier)
        return
    }
    val colorScheme = MaterialTheme.colorScheme
    val surfaceColor = colorScheme.surfaceContainerHigh
    val isDarkSurface = colorScheme.surface.luminance() < colorScheme.onSurface.luminance()
    if (!isShaderGlassSupported) {
        FrostedGlassBackground(hazeState = hazeState, shape = shape, surfaceColor = surfaceColor, isDarkSurface = isDarkSurface, modifier = modifier)
        return
    }
    val hazeInput = remember(hazeState) { HazeInput.Sources(hazeState) }
    val glassStyle =
        remember(shape, surfaceColor, isDarkSurface) {
            GlassStyle.clear.then {
                shape(shape)
                backgroundColor(surfaceColor)
                tint(surfaceColor.copy(alpha = if (isDarkSurface) 0.2f else 0.16f))
                whitePoint(if (isDarkSurface) -0.08f else 0.08f)
                contrast(0f)
                chromaMultiplier(1f)
                specularIntensity(0.32f)
                edgeShadow(Color.Black.copy(alpha = 0.06f))
                ambientResponse(0.12f)
            }
        }
    Box(
        modifier =
            modifier.hazeGlass(
                input = hazeInput,
                style = glassStyle,
                performanceMode = HazePerformanceMode.Default,
                expandLayerBounds = true,
            ),
    )
}

@Composable
private fun FrostedGlassBackground(hazeState: HazeState, shape: RoundedCornerShape, surfaceColor: Color, isDarkSurface: Boolean, modifier: Modifier) {
    val hazeInput = remember(hazeState) { HazeInput.Sources(hazeState) }
    val blurStyle =
        remember(surfaceColor, isDarkSurface) {
            HazeBlurStyle {
                backgroundColor(surfaceColor)
                blurRadius(20.dp)
                noiseFactor(0f)
                colorEffects(listOf(HazeColorEffect.tint(surfaceColor.copy(alpha = if (isDarkSurface) 0.42f else 0.36f))))
                fallbackColorEffect(HazeColorEffect.tint(surfaceColor))
            }
        }
    val rimBrush =
        remember(isDarkSurface) {
            Brush.linearGradient(
                colors =
                    listOf(
                        Color.White.copy(alpha = if (isDarkSurface) 0.22f else 0.5f),
                        Color.White.copy(alpha = 0.04f),
                        Color.White.copy(alpha = if (isDarkSurface) 0.1f else 0.24f),
                    ),
            )
        }
    Box(
        modifier =
            modifier
                .hazeBlur(input = hazeInput, style = blurStyle, expandLayerBounds = true)
                .border(width = 1.dp, brush = rimBrush, shape = shape),
    )
}

/** The cover's colours a mini player background is drawn from: the first four, each standing in for any missing. */
@Immutable
internal data class MiniPlayerBackgroundPalette(val first: Color, val second: Color, val third: Color, val fourth: Color) {
    companion object {
        fun from(colors: List<Color>): MiniPlayerBackgroundPalette? {
            val first = colors.firstOrNull() ?: return null
            val second = colors.getOrElse(1) { first }
            val third = colors.getOrElse(2) { second }
            return MiniPlayerBackgroundPalette(first = first, second = second, third = third, fourth = colors.getOrElse(3) { first })
        }
    }
}
