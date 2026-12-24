package com.lhacenmed.sona.core.navigation.stack

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Density

/**
 * Going back from a layer over all the window's screens, as the full video is: pulled as a screen is, but that it came up from
 * the foot, so it stays in the middle: [BackMotion.DROP]. Let go to go back, it goes its own way out from where the finger left
 * it. [left], 0 to 1, is how far out it is, whichever way it comes and goes: the screens under it, in their [CoverableLayer], are
 * [setBack] by it.
 */
@Stable
class LayerBack(private val left: () -> Float) {
    internal val gesture = BackGesture(BackMotion.DROP)

    /** How far the layer was pulled as it was let go to go back: kept until it is gone. */
    private var letGo by mutableStateOf<Pose?>(null)
    private val pose: Pose? get() = letGo ?: gesture.pose

    /** Whether nothing is pulled, nor on its way back: the layer lies over the whole window. */
    val isAtRest: Boolean get() = pose == null

    /** The window's own corner. */
    val corner: Float get() = gesture.corner

    /** How the layer is drawn this frame in a window this large, its way out aside. */
    fun Density.layer(width: Float, height: Float): Paint = pose?.let { with(gesture) { pulled(it, width, height) } } ?: Still

    /** How the screens under it are drawn this frame. */
    internal val screens: Paint get() = setBack(covered = 1 - left().coerceIn(0f, 1f), pulled = pose?.q ?: 0f)

    internal fun onBack() {
        letGo = gesture.letGo()
    }

    /** Forgets the last way out, as the layer comes in again. */
    fun reset() {
        letGo = null
    }
}

/** Goes back from the layer [back] is of by [onBack], while [isEnabled], pulling it as the system's gesture goes. */
@Composable
fun LayerBackHandler(back: LayerBack, isEnabled: Boolean, onBack: () -> Unit) {
    BackGestureHandler(
        back.gesture,
        isEnabled = isEnabled,
        canGoBack = { isEnabled },
        onBack = {
            back.onBack()
            onBack()
        },
    )
}
