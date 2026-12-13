package com.lhacenmed.sona.core.designsystem

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.compositionContext
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.lifecycle.lifecycleScope
import com.lhacenmed.sona.core.designsystem.component.tip.LocalTipGuide
import com.lhacenmed.sona.core.designsystem.component.tip.TipGuide
import com.lhacenmed.sona.core.designsystem.component.tip.tipTouches
import com.lhacenmed.sona.core.designsystem.effect.ApplyRefreshRate
import com.lhacenmed.sona.core.designsystem.effect.ProvideSonaHaptics
import com.lhacenmed.sona.core.designsystem.effect.SonaEffects
import com.lhacenmed.sona.core.designsystem.effect.isHighRefreshRate
import com.lhacenmed.sona.core.designsystem.effect.rememberSupportedHighestFps
import com.lhacenmed.sona.core.designsystem.gesture.holdClaimedFingers
import com.lhacenmed.sona.core.designsystem.motion.ProvideRubberBandOverscroll
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * How long a window's first frame may be held - see [SonaActivity.holdFirstFrameUntil].
 *
 * It is a safety valve, not a budget: what is waited for is normally ready in a few milliseconds. If
 * something is genuinely slow (a first run with no cache, a device under memory pressure), showing the
 * app with its loading placeholders beats holding a frozen launch screen indefinitely.
 */
const val MAX_FIRST_FRAME_HOLD_MILLIS = 1_200L

/**
 * The activity every Sona screen is hosted in.
 *
 * It knows when it starts another activity, which is what a popup menu needs to close the way a native
 * one does: left in place for the new activity to slide in over, rather than animated away on a main
 * thread that is busy starting that activity. Every start funnels through [startActivityForResult] -
 * [startActivity] and activity result launchers alike - so nothing that starts an activity has to say
 * so itself.
 *
 * Every screen is drawn edge to edge, behind the status and navigation bars, from its very first
 * frame: the screens pad themselves by the bars' insets, and nothing of the window theme is left to
 * show beneath them. How the bars' icons are drawn follows the Compose theme - see `SonaTheme`.
 *
 * Every window moves and feels as [SonaEffects] says, whatever it shows. Its animations run at its pace -
 * the window's compositions are run with it as Android runs them with its own animator scale, so every
 * Compose animation follows it, the dialogs and sheets opened over the window included, with nothing to
 * check it one by one. And the content set with [setSonaContent] asks the display for its fastest mode
 * when that is forced, gives its haptics only while they are on, rubber-bands every list at its ends, and
 * keeps each finger with the drag that claimed it until it lifts - see [holdClaimedFingers].
 *
 * An AppCompat activity, so it reads in the language picked in Settings on every Android version - see
 * `AppCompatDelegate.setApplicationLocales`.
 */
abstract class SonaActivity : AppCompatActivity() {

    private var hasStartedActivity = false

    /** Whether this window shows the Private Folder, and is kept out of screenshots and previews whatever the user set. */
    protected var showsPrivateContent by mutableStateOf(false)

    // Android clears a language picked for the app without working out the direction again: the system's Arabic comes
    // back laid out left to right until the process restarts. So the direction is always the language's own, in the
    // resources every view and composable reads from, from the first frame - and the manifest's `layoutDirection` keeps
    // that lone wrong change from recreating the screen.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        // The base AppCompat gave, so the language read is the one picked in Settings on every Android version.
        val language = baseContext.resources.configuration.locales[0]
        applyOverrideConfiguration(Configuration().apply { setLayoutDirection(language) })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        // The keyboard is one more inset, never a reason to slide the window: left to pan, Android would push
        // the whole screen up - its top bar off the top - to clear a field. The screens whose fields it would
        // cover make room for it themselves, so a field it opens for is scrolled into view beneath the bar.
        // Deprecated only for windows that fit the system bars; an edge-to-edge window still needs it not to pan.
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        super.onCreate(savedInstanceState)
        window.decorView.compositionContext =
            window.decorView.createLifecycleAwareWindowRecomposer(SonaEffects.motionDurationScale, lifecycle)
    }

    /** Sets this activity's content, moving and feeling as [SonaEffects] says - see [SonaActivity]. */
    protected fun setSonaContent(content: @Composable () -> Unit) {
        setContent {
            WindowRefreshRate()
            val isSecure = SonaEffects.areScreenshotsBlocked || showsPrivateContent
            SideEffect {
                if (isSecure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            // The window's tips - see TipCoach - told of every touch, so one never shows in the middle of something.
            val tipGuide = remember { TipGuide() }
            ProvideSonaHaptics {
                ProvideRubberBandOverscroll {
                    CompositionLocalProvider(LocalTipGuide provides tipGuide) {
                        // Passing the window's constraints on as they are, so the content is laid out as if
                        // it were the root.
                        Box(modifier = Modifier.tipTouches(tipGuide).holdClaimedFingers(), propagateMinConstraints = true) { content() }
                    }
                }
            }
        }
    }

    /**
     * Holds this window's first frame until [awaitReady] returns, so the first thing the user sees is the
     * app as they set it up - their font, their colours, their library - rather than defaults corrected a
     * moment later. On Android 12+ the system launch screen stays up for as long as the frame is held.
     * What is already ready costs nothing: the frame is released before it was ever due. [onReleased] hears the moment
     * the frame is let go.
     */
    protected fun holdFirstFrameUntil(awaitReady: suspend () -> Unit, onReleased: () -> Unit = {}) {
        var isHeld = true
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (isHeld) return false
                content.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
        lifecycleScope.launch {
            withTimeoutOrNull(MAX_FIRST_FRAME_HOLD_MILLIS.milliseconds) { awaitReady() }
            isHeld = false
            // A held frame never draws, so nothing else asks for the next one.
            content.invalidate()
            onReleased()
        }
    }

    /** Runs [action] and returns whether it started another activity. */
    fun startsActivity(action: () -> Unit): Boolean {
        hasStartedActivity = false
        action()
        return hasStartedActivity
    }

    // Every start - startActivity and an activity-result launcher's alike - passes through this one, deprecated or
    // not: no other method sees them all.
    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        hasStartedActivity = true
        super.startActivityForResult(intent, requestCode, options)
    }
}

/** The display's fastest mode, asked of this window's root view while [SonaEffects] forces it. */
@Composable
private fun WindowRefreshRate() {
    val supportedHighestFps = rememberSupportedHighestFps()
    ApplyRefreshRate(
        isEnabled = SonaEffects.isHighRefreshRateForced && isHighRefreshRate(supportedHighestFps),
        targetFps = supportedHighestFps,
    )
}
