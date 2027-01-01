package com.lhacenmed.sona.core.navigation.stack

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lhacenmed.sona.core.designsystem.component.screen.LocalScreenCovered
import com.lhacenmed.sona.core.designsystem.motion.LocalScreenAway
import com.lhacenmed.sona.core.designsystem.motion.rememberScreenAway

/**
 * Everything of the window that lies under the full-screen video. While that [isCovered] it lives as a screen under another
 * does - its back handlers silent, its dialogs away - and once it [isHidden], nothing of it left to see, it is stopped, not
 * drawn, and left laid out as it was: the window turning on its side for the video lays none of it out again. As the video comes
 * and goes over it, it is drawn as [back] says: see [setBack].
 */
@Composable
fun CoverableLayer(isCovered: Boolean, isHidden: () -> Boolean, back: LayerBack, backdrop: Color = MaterialTheme.colorScheme.background, content: @Composable () -> Unit) {
    val lastConstraints = remember { arrayOfNulls<Constraints>(1) }
    val state = when {
        !isCovered -> Lifecycle.State.RESUMED
        // Pulled aside by a finger, the video uncovers it as it was left: it wakes once gone back to, so the pull is drawing alone.
        isHidden() || !back.isAtRest -> Lifecycle.State.CREATED
        else -> Lifecycle.State.STARTED
    }
    Box(
        modifier = Modifier.background(backdrop).layout { measurable, constraints ->
            // Asked here, not in composition: back from the background, the window draws a frame before anything is composed.
            val shown = !isHidden()
            val used = lastConstraints[0]?.takeUnless { shown } ?: constraints
            if (shown) lastConstraints[0] = constraints
            val placeable = measurable.measure(used)
            layout(constraints.maxWidth, constraints.maxHeight) { if (shown) placeable.place(0, 0) }
        },
        propagateMinConstraints = true,
    ) {
        PageBox(backdrop, corner = { back.corner }, paint = { _, _ -> back.screens }) {
            ProvideCovered(state, rememberUpdatedState(isCovered), content)
        }
    }
}

/** [content] living to [state] at most, told whether it [isCovered], and what changed while it was away shown at once - see `ScreenAway`. */
@Composable
internal fun ProvideCovered(state: Lifecycle.State, isCovered: State<Boolean>, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLifecycleOwner provides rememberPageLifecycle(state), LocalScreenCovered provides isCovered) {
        CompositionLocalProvider(LocalScreenAway provides rememberScreenAway(), content = content)
    }
}
