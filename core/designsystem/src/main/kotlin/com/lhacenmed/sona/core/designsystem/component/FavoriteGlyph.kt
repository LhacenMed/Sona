package com.lhacenmed.sona.core.designsystem.component

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons

private val FillEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private const val FILL_MILLIS = 300

/**
 * The heart every favorite button draws - the player's, the mini player's, the queue's, a header's: filling from its foot as
 * something becomes a favorite and emptying as it no longer is, in its button's own colour.
 */
@Composable
fun FavoriteGlyph(isFavorite: Boolean, contentDescription: String?, modifier: Modifier = Modifier) {
    val level = animateFloatAsState(if (isFavorite) 1f else 0f, tween(FILL_MILLIS, easing = FillEasing), label = "favoriteFill")
    Box(modifier = modifier) {
        Icon(SonaIcons.FavoriteBorder, contentDescription = contentDescription, modifier = Modifier.fillMaxSize())
        Icon(
            SonaIcons.Favorite,
            contentDescription = null,
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    clipRect(top = size.height * (1f - level.value)) { this@drawWithContent.drawContent() }
                },
        )
    }
}
