package com.lhacenmed.sona.core.designsystem

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.compositionContext
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.compose.ui.unit.IntRect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.lhacenmed.sona.core.designsystem.effect.ProvideSonaHaptics
import com.lhacenmed.sona.core.designsystem.effect.SonaEffects
import com.lhacenmed.sona.core.designsystem.gesture.holdClaimedFingers

/**
 * A window of Sona's own over other apps, as `AppPermission.DISPLAY_OVER_APPS` allows: [content] alone, where [place] puts it,
 * so what lies around it is used as ever. It moves and feels as [SonaEffects] says, as [SonaActivity] does. [context] is the
 * activity's it stands in for, and must outlive it.
 */
class SonaOverlayWindow(context: Context, content: @Composable () -> Unit) {
    // The application's: the activity's own would tie the window to it, and hide it with it.
    private val windowManager = context.applicationContext.getSystemService(WindowManager::class.java)
    private val owner = OverlayOwner()
    private val params = LayoutParams(
        1,
        1,
        LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            LayoutParams.FLAG_HARDWARE_ACCELERATED or (if (SonaEffects.areScreenshotsBlocked) LayoutParams.FLAG_SECURE else 0),
        PixelFormat.TRANSLUCENT,
    ).apply {
        // Placed by the display's own corner, cutouts and bars and all.
        @SuppressLint("RtlHardcoded")
        gravity = Gravity.TOP or Gravity.LEFT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }
    private val root = OverlayRoot(context).apply {
        setViewTreeLifecycleOwner(owner)
        setViewTreeSavedStateRegistryOwner(owner)
        compositionContext = createLifecycleAwareWindowRecomposer(SonaEffects.motionDurationScale, owner.lifecycle)
        addView(
            ComposeView(context).apply {
                setContent { ProvideSonaHaptics { Box(Modifier.holdClaimedFingers(), propagateMinConstraints = true) { content() } } }
            },
        )
    }
    private var isShown = false

    fun show() {
        if (isShown) return
        isShown = true
        windowManager.addView(root, params)
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
    }

    /** Stands at [bounds] of the display. What it shows fades by itself: a window with no alpha is not drawn, and its frames wait. */
    fun place(bounds: IntRect) {
        val width = bounds.width.coerceAtLeast(1)
        val height = bounds.height.coerceAtLeast(1)
        if (!isShown || (params.x == bounds.left && params.y == bounds.top && params.width == width && params.height == height)) return
        params.x = bounds.left
        params.y = bounds.top
        params.width = width
        params.height = height
        windowManager.updateViewLayout(root, params)
    }

    /** Takes it off the screen, for good. */
    fun remove() {
        if (!isShown) return
        isShown = false
        windowManager.removeView(root)
        owner.lifecycle.currentState = Lifecycle.State.DESTROYED
    }
}

/** What a composition asks of its window, which an activity would have given. */
private class OverlayOwner : SavedStateRegistryOwner {
    override val lifecycle = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this).apply { performRestore(null) }
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry
}

/**
 * Tells every touch by where the window stood as the finger came down. The window moves under the finger dragging it, and told by
 * where it stands now, a touch would take that movement back off the finger's own: the window would tremble rather than follow.
 */
private class OverlayRoot(context: Context) : FrameLayout(context) {
    private var downLeft = 0f
    private var downTop = 0f

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            downLeft = event.rawX - event.x
            downTop = event.rawY - event.y
        }
        event.offsetLocation(event.rawX - event.x - downLeft, event.rawY - event.y - downTop)
        return super.dispatchTouchEvent(event)
    }
}
