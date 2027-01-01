package com.lhacenmed.sona.core.designsystem.component.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer

/** The same colour the bar draws, including its current lift and theme transition. */
class TopBarSurface(val color: () -> Color) {
    var height by mutableFloatStateOf(0f)
        internal set
}

/** Each page keeps its own bar. Only the front page supplies the enclosing player and video previews. */
class PageBackdrop {
    private var bar by mutableStateOf<(() -> TopBarSurface?)?>(null)
    val topBar get() = bar?.invoke()

    var artwork by mutableStateOf<GraphicsLayer?>(null)
        internal set

    @Composable
    fun FollowBar(source: () -> TopBarSurface?) {
        DisposableEffect(this, source) {
            bar = source
            onDispose { if (bar === source) bar = null }
        }
    }
}

val LocalPageBackdrop = staticCompositionLocalOf<PageBackdrop?> { null }

/** Share just the full-window background, including its crossfades, before any controls or text are drawn. */
@Composable
fun Modifier.pageArtwork(): Modifier {
    val page = LocalPageBackdrop.current ?: return this
    val layer = rememberGraphicsLayer()
    DisposableEffect(page, layer) {
        page.artwork = layer
        onDispose { if (page.artwork === layer) page.artwork = null }
    }
    return drawWithContent {
        layer.record { this@drawWithContent.drawContent() }
        drawLayer(layer)
    }
}
