package com.lhacenmed.sona.feature.video

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.ViewModel
import com.lhacenmed.sona.core.datastore.VideoSettings
import com.lhacenmed.sona.core.model.VideoPopupStyle
import com.lhacenmed.sona.core.navigation.AppNavigator
import com.lhacenmed.sona.core.navigation.stack.LayerBack
import com.lhacenmed.sona.core.navigation.stack.ScreenStack
import com.lhacenmed.sona.feature.playback.PlaybackController
import com.lhacenmed.sona.feature.playback.VideoPlayback
import com.lhacenmed.sona.feature.playback.VideoScreenRequest
import com.lhacenmed.sona.feature.video.popup.AndroidPopup
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/**
 * The video player of a window, over all its screens: full, covering them; floating, small over a corner of them while they are
 * used; or, the app left, floating the same over other apps. The same player throughout.
 */
@HiltViewModel
class VideoPlayerWindow @Inject constructor(
    private val videoPlayback: VideoPlayback,
    private val playbackController: PlaybackController,
    private val videoSettings: VideoSettings,
    internal val own: OwnVideoWindow,
) : ViewModel() {
    /** Which opening of a video it shows - see [com.lhacenmed.sona.feature.playback.VideoPlaybackState.opening] - 0 with none. */
    internal var opening by mutableLongStateOf(0L)
        private set

    /** Whether it floats over the screens, rather than covering them. */
    internal var isFloating by mutableStateOf(false)
        private set

    /** Whether it floats over other apps now, in a window of its own, the app left - see [com.lhacenmed.sona.feature.video.popup.VideoPopup]. */
    var isOut by mutableStateOf(false)
        internal set

    /** Whether the whole window is Android's pop-up now - only the video's own ever is: see [VideoActivity]. */
    internal var isInPopup by mutableStateOf(false)

    /** Opened to float, it is not seen until it does - see [VideoActivity]. */
    internal var awaitsPopup by mutableStateOf(false)

    /** That pop-up, as Android was last told of it. */
    internal var androidPopup = AndroidPopup()

    /** Whether a screen lies over the video, which is not left for another app then - see [VideoActivity]. */
    internal var isLeftForScreen by mutableStateOf(false)

    /** Where it floated out there as the app was come back to, for it to go on from. */
    internal var cameFrom: Rect? = null

    /** The video over, and the player on its way out. */
    internal var isLeaving by mutableStateOf(false)

    /** Whether the video is the Private Folder's: the window is kept out of screenshots and the recent apps' preview. */
    var isPrivate by mutableStateOf(false)
        internal set

    internal val placement = VideoPlacement()

    /** The player over the app's screens: the video's own window's while that is full over them, else this one. They are drawn by its moves. */
    val shown: VideoPlayerWindow get() = own.window?.takeIf { it.isOpen && !it.isInPopup } ?: this

    /** Whether a video opens in a window of its own, as Android's pop-up asks for - see [VideoPopupStyle]. */
    internal val opensOwnWindow: Boolean get() = videoSettings.popupStyle.value == VideoPopupStyle.ANDROID

    /** Whether its video is the one being watched, rather than one since over. */
    internal val isCurrent: Boolean get() = isOpen && videoPlayback.state.value.opening == opening

    /** The videos to open, each taken once - see [VideoPlayback.openings]. */
    internal val openings: Flow<VideoScreenRequest> = videoPlayback.openings

    /** Going back from the full player: what lies under it is drawn by it too - see [LayerBack]. */
    val back: LayerBack get() = placement.back

    /** Whether it shows a video, or is on its way out from one. */
    val isOpen: Boolean get() = opening != 0L

    /** Whether the player covers the screens: full. */
    val coversScreens: Boolean get() = isOpen && !isLeaving && !isFloating && !isInPopup

    /** Whether the window is stood, lit and cleared of its bars for the player, as it is only for the full one. */
    internal val ownsWindow: Boolean get() = isOpen && !isLeaving && !isFloating

    /** Whether nothing of the screens beneath is left to see. */
    val hidesScreens: Boolean get() = coversScreens && placement.isFull

    /** Shows the video just opened, as asked: full over the screens, or floating over them. */
    internal fun open(request: VideoScreenRequest) {
        // Full already, a video chosen there takes the last one's place; floating, it goes on floating or opens out as asked.
        opening = request.opening
        placement.isTucked = false
        isFloating = request.isFloating
        isLeaving = false
    }

    internal fun float() {
        if (!isFloating) placement.isTucked = false
        isFloating = true
    }

    internal fun expand() {
        isFloating = false
    }

    /** The player of [opening] has left the screen. Another opened meanwhile has its place already. */
    internal fun onLeft(opening: Long) {
        if (this.opening != opening) return
        this.opening = 0L
        placement.back.reset()
        placement.lastFrame = null
        isLeaving = false
        isPrivate = false
    }

    /** The app is in front: a video its pop-up left playing as audio is watched again. */
    internal fun onInFront() = playbackController.watchOnReturn()
}

/** What the app's window and the video's own share, the two lying one over the other - see [VideoActivity]. */
@Singleton
class OwnVideoWindow @Inject constructor() {
    /** The video's own window, while there is one over the app's. */
    internal var window by mutableStateOf<VideoPlayerWindow?>(null)

    /** The app's screens, for one opened from the video to open there, under its pop-up. */
    internal var app by mutableStateOf<AppScreens?>(null)
}

internal class AppScreens(val stack: ScreenStack, val onGoToChannel: ((AppNavigator, name: String) -> Unit)?)
