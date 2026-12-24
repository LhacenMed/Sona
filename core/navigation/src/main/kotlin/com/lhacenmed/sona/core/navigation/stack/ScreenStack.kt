package com.lhacenmed.sona.core.navigation.stack

import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.os.BundleCompat
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.lhacenmed.sona.core.navigation.Screen
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.Serializable
import javax.inject.Inject

/** What lies over every screen, one of each for the whole window: the player, and the video over it. */
enum class Layer { PLAYER, VIDEO }

/**
 * One opening of a screen, told from any other - the same [screen] can be open twice - by its [id], which it keeps as those
 * under it close. The window's own first place - the library - is no [Screen], and has none.
 *
 * [isArrival]: the app arrived on it from a tap outside it, so it is there at once, nothing moving in. [arrivesAtPlaying]: at
 * its playing row, the full player over it. [openedFrom]: the layer it was opened from, which opens out again as it closes.
 */
internal data class OpenScreen(
    val id: Int,
    val screen: Screen?,
    val isArrival: Boolean = false,
    val arrivesAtPlaying: Boolean = false,
    val openedFrom: Layer? = null,
) : Serializable

/**
 * What a change of screen asks of the layers over the screens: [opened] to open out, any other to step aside to its small
 * form, so the screen come to is seen. Each answers once - see [LayerCallEffect].
 */
internal class LayerCall(val opened: Layer?) {
    private val answered = mutableSetOf<Layer>()

    /** Whether [layer] has yet to answer, which it now does. */
    fun answer(layer: Layer): Boolean = answered.add(layer)

    fun isAnsweredBy(layer: Layer): Boolean = layer in answered
}

/**
 * Where a window is: the screens open in it, one over another, the window's own first place under them all - which stays. Held
 * by the window's activity and drawn by [ScreenStackHost].
 *
 * Kept as the window is recreated, and with its saved state once the process is gone.
 */
@HiltViewModel
class ScreenStack @Inject constructor(saved: SavedStateHandle) : ViewModel() {
    // One value, replaced whole and never filled in after it is made: made wherever it is first asked for, be it where state
    // may only be read, and every reader sees one stack or the next.
    internal var screens: List<OpenScreen> by mutableStateOf(restored(saved) ?: listOf(OpenScreen(id = 0, screen = null)))
        private set
    internal val top: OpenScreen get() = screens.last()

    /** What the last change of screen asks of the player and the video. */
    internal var layerCall: LayerCall? by mutableStateOf(null)
        private set

    /** How many Private Folder screens are composed: one gone back from still is, on its way out - told by [ScreenStackHost]. */
    internal var drawnPrivateScreens by mutableIntStateOf(0)

    /** Whether anything over the window's own first place is open. */
    val isCovered: Boolean get() = screens.size > 1

    /** Whether the screen on top is the Private Folder's: the player over it then plays the folder's media alone. */
    val isTopPrivate: Boolean get() = top.screen?.isPrivate == true

    /** Whether the player is laid over the screen on top - see [Screen.hasPlayer]. */
    val hasPlayer: Boolean get() = top.screen?.hasPlayer != false

    /** Whether a Private Folder screen is open, or still on its way out: the window is then kept out of screenshots and previews. */
    val isPrivate: Boolean get() = drawnPrivateScreens > 0 || screens.any { it.screen?.isPrivate == true }

    init {
        saved.setSavedStateProvider(SAVED_SCREENS) { Bundle().apply { putSerializable(SAVED_SCREENS, ArrayList(screens)) } }
    }

    /**
     * Opens [screen], from the screen on top or a layer over it, which steps aside. The one on top is not stacked on itself: a
     * double tap opens once, and a layer opening the screen beneath it only steps aside.
     */
    internal fun open(screen: Screen, from: Layer? = null) {
        if (top.screen != screen) screens += OpenScreen(nextId(), screen, openedFrom = from)
        call(null)
    }

    internal fun back() {
        if (isCovered) close(top.id)
    }

    /** Takes one screen out, wherever it stands; the first stays. The layer the one on top was opened from opens out again. */
    internal fun close(id: Int) {
        val closed = screens.drop(1).find { it.id == id } ?: return
        val wasOnTop = closed == top
        screens -= closed
        if (wasOnTop && closed.openedFrom != null) call(closed.openedFrom)
    }

    /** Back to the window's own first place, everything over it closed. */
    fun closeAll() {
        screens = screens.take(1)
        call(null)
    }

    /**
     * Opens [screen] as the app arriving on it from a tap outside it: over the first place alone, already there, nothing
     * sliding in. With [atPlaying] - the list the queue plays from - at its playing row, the full player over it.
     */
    fun arriveAt(screen: Screen, atPlaying: Boolean = false) {
        screens = screens.take(1) + OpenScreen(nextId(), screen, isArrival = true, arrivesAtPlaying = atPlaying)
        call(Layer.PLAYER.takeIf { atPlaying })
    }

    /** Has [opened] open out over the screens, and any other layer step aside - or, null, every one. */
    fun call(opened: Layer?) {
        layerCall = LayerCall(opened)
    }

    /** Whether [layer] is called to open out, and has yet to: so it can be there from its very first frame. */
    fun isCalled(layer: Layer): Boolean = layerCall?.let { it.opened == layer && !it.isAnsweredBy(layer) } == true

    private fun nextId(): Int = screens.maxOf { it.id } + 1

    private companion object {
        const val SAVED_SCREENS = "screens"

        /** Null too where they cannot be read back - saved by a version of the app whose screens were others. */
        fun restored(saved: SavedStateHandle): List<OpenScreen>? = runCatching {
            saved.get<Bundle>(SAVED_SCREENS)
                ?.apply { classLoader = OpenScreen::class.java.classLoader }
                ?.let { BundleCompat.getSerializable(it, SAVED_SCREENS, ArrayList::class.java) }
                ?.map { it as OpenScreen }
                ?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }
}
