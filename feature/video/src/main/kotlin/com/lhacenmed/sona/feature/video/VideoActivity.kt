package com.lhacenmed.sona.feature.video

import android.app.ActivityOptions
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.designsystem.SonaActivity
import com.lhacenmed.sona.core.designsystem.theme.AppCoverStyle
import com.lhacenmed.sona.core.designsystem.theme.AppFastScrollTouchArea
import com.lhacenmed.sona.core.designsystem.theme.AppTheme
import com.lhacenmed.sona.core.designsystem.theme.SonaTheme
import com.lhacenmed.sona.core.navigation.stack.ScreenStack
import com.lhacenmed.sona.core.navigation.stack.ScreenStackHost
import com.lhacenmed.sona.feature.playback.VideoScreenRequest
import com.lhacenmed.sona.feature.video.popup.AndroidPopup
import com.lhacenmed.sona.feature.video.popup.hasAndroidPopups
import com.lhacenmed.sona.feature.video.popup.popupParams
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.first

private const val EXTRA_OPENING = "opening"
private const val EXTRA_FLOATING = "floating"
private const val EXTRA_OVER_OTHER_APP = "overOtherApp"

/**
 * Opens [request] in the video's own window, full or in Android's pop-up. [sharedUri] is a file another app let Sona read only for
 * as long as what it opened stays open: handed on, so the video can still be read once that has closed.
 */
fun Context.openVideoWindow(request: VideoScreenRequest, sharedUri: Uri? = null) {
    val intent = Intent(this, VideoActivity::class.java)
        .putExtra(EXTRA_OPENING, request.opening)
        .putExtra(EXTRA_FLOATING, request.isFloating)
        .putExtra(EXTRA_OVER_OTHER_APP, sharedUri != null)
        .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
    if (sharedUri != null) {
        intent.clipData = ClipData.newRawUri(null, sharedUri)
        // Opened for another app, by a window that closes at once: a task of its own, which floats and opens back out whole.
        // Launched straight into the pop-up, that would be the other window's, and the system would close the two together.
        intent.addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
        )
        startActivity(intent)
    } else if (request.isFloating && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && hasAndroidPopups()) {
        // Straight into the pop-up, never a moment full first.
        startActivity(intent, ActivityOptions.makeLaunchIntoPip(popupParams(AndroidPopup())).toBundle())
    } else {
        startActivity(intent)
    }
}

/**
 * The video player in a window of its own, for it to float in Android's pop-up - which is always a window whole - over the app's
 * screens as over other apps: see `VideoPopupStyle`. Seen through but for the video, and never animated by Android, it comes and
 * goes, and goes back under the finger, over the app's window just as it does within it - see [VideoPlayerWindow.shown].
 */
@AndroidEntryPoint
class VideoActivity : SonaActivity() {

    @Inject
    lateinit var appTheme: AppTheme

    @Inject
    lateinit var appCoverStyle: AppCoverStyle

    @Inject
    lateinit var appFastScrollTouchArea: AppFastScrollTouchArea

    @Inject
    lateinit var ownWindow: OwnVideoWindow

    private val video: VideoPlayerWindow by viewModels()

    /** The screens opened over the video, where the app's own cannot be. */
    private val screens: ScreenStack by viewModels()

    override val showsPrivateContent: Boolean get() = screens.isPrivate || video.isPrivate

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isOverOtherApp = intent.getBooleanExtra(EXTRA_OVER_OTHER_APP, false)
        if (!video.isOpen) video.open(VideoScreenRequest(intent.getLongExtra(EXTRA_OPENING, 0L), isFloating = false))
        // Its video over by now - another tapped since, or the process gone and this brought back - there is nothing to show.
        if (!video.isCurrent) {
            finish()
            return
        }
        if (!isOverOtherApp) ownWindow.window = video
        // Opened from another app, the process may only just have started: the theme is worked out first.
        holdFirstFrameUntil(appTheme::awaitReady)
        val floatsAtOnce = savedInstanceState == null && intent.getBooleanExtra(EXTRA_FLOATING, false)
        setSonaContent {
            val themeConfig by appTheme.config.collectAsStateWithLifecycle()
            val coverStyle by appCoverStyle.style.collectAsStateWithLifecycle()
            val fastScrollTouchArea by appFastScrollTouchArea.touchArea.collectAsStateWithLifecycle()
            SonaTheme(config = themeConfig, coverStyle = coverStyle, fastScrollTouchArea = fastScrollTouchArea) {
                VideoPlayerLayer(
                    window = video,
                    stack = screens,
                    themeConfig = themeConfig,
                    host = if (isOverOtherApp) VideoHost.OWN_OVER_OTHER_APP else VideoHost.OWN,
                    floatsAtOnce = floatsAtOnce,
                )
                ScreenStackHost(screens, backdrop = Color.Transparent) {}
                SideEffect { video.isLeftForScreen = screens.isCovered }
                LaunchedEffect(Unit) {
                    snapshotFlow { video.isOpen }.first { !it }
                    finish()
                }
            }
        }
    }

    override fun finish() {
        super.finish()
        withoutTransition()
    }

    override fun onDestroy() {
        if (ownWindow.window === video) ownWindow.window = null
        super.onDestroy()
    }

    private fun withoutTransition() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}
