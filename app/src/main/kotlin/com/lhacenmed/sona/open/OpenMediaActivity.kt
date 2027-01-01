package com.lhacenmed.sona.open

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.designsystem.SonaActivity
import com.lhacenmed.sona.core.designsystem.theme.AppCoverStyle
import com.lhacenmed.sona.core.designsystem.theme.AppFastScrollTouchArea
import com.lhacenmed.sona.core.designsystem.theme.AppTheme
import com.lhacenmed.sona.core.designsystem.theme.SonaTheme
import com.lhacenmed.sona.core.navigation.stack.CoverableLayer
import com.lhacenmed.sona.core.navigation.stack.ScreenStack
import com.lhacenmed.sona.core.navigation.stack.ScreenStackHost
import com.lhacenmed.sona.feature.playback.PlaybackController
import com.lhacenmed.sona.feature.playback.VideoPlayback
import com.lhacenmed.sona.feature.video.VideoHost
import com.lhacenmed.sona.feature.video.VideoPlayerLayer
import com.lhacenmed.sona.feature.video.VideoPlayerWindow
import com.lhacenmed.sona.feature.video.openVideoWindow
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Where another app's "Open with", or a share, lands with a track or a video: played over that app without opening Sona -
 * a track in [TrackPopup], on a player of its own; a video in the video player, floating over that app, or opened out to the
 * whole screen in this window, which other apps' files can be read by for as long as it is open - behind, while it floats; or,
 * where videos float in Android's pop-up, in a window of its own this one hands it on to. A video of the
 * library plays as itself, remembered as any other; anything else joins nothing, nor leaves anything behind.
 *
 * A task of its own, kept out of Recents, so it opens over the app it was opened from whatever of Sona is open, and goes
 * with it. A track's popup closes - and its track stops - as it leaves the screen; a file opened while it shows takes its
 * place.
 */
@AndroidEntryPoint
class OpenMediaActivity : SonaActivity() {

    @Inject
    lateinit var appTheme: AppTheme

    @Inject
    lateinit var appCoverStyle: AppCoverStyle

    @Inject
    lateinit var appFastScrollTouchArea: AppFastScrollTouchArea

    @Inject
    lateinit var playbackController: PlaybackController

    @Inject
    lateinit var videoPlayback: VideoPlayback

    @Inject
    lateinit var libraryRepository: LibraryRepository

    private val popup: TrackPopupViewModel by viewModels()
    private val video: VideoPlayerWindow by viewModels()

    /** The screens opened from the video. */
    private val screens: ScreenStack by viewModels()

    /** The file opened, which this window alone may read: handed on to the video's own window, where it opens in that. */
    private var openedUri: Uri? = null

    /** Whether what was opened is a video. */
    private var isWatching by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!open(intent)) return
        holdFirstFrameUntil(appTheme::awaitReady)
        setSonaContent {
            val themeConfig by appTheme.config.collectAsStateWithLifecycle()
            val coverStyle by appCoverStyle.style.collectAsStateWithLifecycle()
            val fastScrollTouchArea by appFastScrollTouchArea.touchArea.collectAsStateWithLifecycle()
            SonaTheme(config = themeConfig, coverStyle = coverStyle, fastScrollTouchArea = fastScrollTouchArea) {
                if (isWatching) {
                    CoverableLayer(isCovered = video.coversScreens, isHidden = { video.hidesScreens }, back = video.back, backdrop = Color.Transparent) {
                        ScreenStackHost(screens, backdrop = Color.Transparent) {}
                    }
                    VideoPlayerLayer(
                        window = video,
                        stack = screens,
                        themeConfig = themeConfig,
                        host = VideoHost.OVER_OTHER_APP,
                        openOwnWindow = {
                            openVideoWindow(it, sharedUri = openedUri)
                            finish()
                        },
                    )
                    // The video over, there is nothing here: the app beneath is all there is again.
                    LaunchedEffect(Unit) {
                        snapshotFlow { video.isOpen }.dropWhile { !it }.first { !it }
                        finish()
                    }
                } else {
                    TrackPopup(viewModel = popup, onClose = ::finish)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        open(intent)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !video.isOut) finish()
    }

    /** Plays what [intent] opens; false where there is nothing to, and this closes. */
    private fun open(intent: Intent): Boolean {
        val media = openedMediaOf(intent)
        if (media == null) {
            finish()
            return false
        }
        openedUri = media.uri
        isWatching = media.isVideo
        if (media.isVideo) {
            popup.player.pause()
            watch(media)
        } else {
            videoPlayback.close()
            popup.player.play(media.uri, media.title)
        }
        return true
    }

    /** Has the video player float [media] over the app it came from. */
    private fun watch(media: OpenedMedia) {
        lifecycleScope.launch {
            val libraryVideo = withContext(Dispatchers.IO) { devicePathOf(media.uri) }
                ?.let { libraryRepository.trackAt(it) }
                ?.takeIf { it.isVideo }
            val lastOpening = videoPlayback.state.value.opening
            if (libraryVideo != null) {
                playbackController.playTracks(listOf(libraryVideo), startIndex = 0, opensFloating = true)
            } else {
                playbackController.watchOutsideVideo(media.uri, media.title)
            }
            // The very video already playing simply goes on, in the window it is in: none opens here.
            if (videoPlayback.state.value.opening == lastOpening && !video.isOpen) finish()
        }
    }
}
