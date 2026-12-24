package com.lhacenmed.sona.feature.video.surface

import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/**
 * The surface the video's picture is drawn on, handed to the player as it is created - which starts the picture
 * being decoded - and taken back as it leaves, which stops it.
 *
 * A [SurfaceView] rather than a texture: the decoder draws straight onto the display's own layer, with no copy
 * through the app's - the cheapest way to show video, and the only one that keeps HDR and protected content.
 * It is sized by [VideoFrame], and follows the player drawn smaller and moved about the window as it floats.
 */
@Composable
internal fun VideoSurface(
    onAvailable: (SurfaceView) -> Unit,
    onGone: (SurfaceView) -> Unit,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        factory = { context -> SurfaceView(context).also(onAvailable) },
        onRelease = onGone,
        modifier = modifier,
    )
}

/**
 * [VideoSurface], drawn among the rest of its window instead: what a window that ends where its picture does needs, a layer of
 * the display's own showing past its rounded corners, and trailing it as it is resized.
 */
@Composable
internal fun VideoTexture(onAvailable: (View) -> Unit, onGone: (View) -> Unit) {
    AndroidView(
        factory = { context -> TextureView(context).also(onAvailable) },
        onRelease = onGone,
    )
}
