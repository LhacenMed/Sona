package com.lhacenmed.sona.feature.library.options

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.designsystem.component.swipe.SwipeAction
import com.lhacenmed.sona.core.designsystem.component.swipe.SwipeActionTone
import com.lhacenmed.sona.core.designsystem.component.swipe.SwipeActions
import com.lhacenmed.sona.core.model.PlaybackParent
import com.lhacenmed.sona.feature.library.options.OptionsAction.DELETE
import com.lhacenmed.sona.feature.library.options.OptionsAction.DELETE_FROM_DEVICE
import com.lhacenmed.sona.feature.library.options.OptionsAction.EXCLUDE
import com.lhacenmed.sona.feature.library.options.OptionsAction.PLAY
import com.lhacenmed.sona.feature.library.options.OptionsAction.PLAY_NEXT
import com.lhacenmed.sona.feature.library.options.OptionsAction.QUEUE_ADD
import com.lhacenmed.sona.feature.library.options.OptionsAction.REMOVE_FROM_MOST_PLAYED
import com.lhacenmed.sona.feature.library.options.OptionsAction.REMOVE_FROM_PLAYLIST
import com.lhacenmed.sona.feature.library.options.OptionsAction.REMOVE_FROM_RECENTLY_PLAYED
import com.lhacenmed.sona.feature.library.options.OptionsAction.SHUFFLE

/**
 * Which two of a row's options its swipes carry out - the one definition every row's swipes come from: [startToEnd] for a
 * swipe towards the row's end - rightwards, left to right - the same for every row, and [endToStart] for one towards its
 * start. Each is carried out exactly as the options sheet carries it out, toast included, and drawn with the sheet's own
 * icon for it.
 */
internal enum class OptionsSwipe(val endToStart: OptionsAction) {
    /** Joins the queue - a list's rows, whose tracks join what is already playing. */
    QUEUE(endToStart = QUEUE_ADD),

    /** Shuffles - a collection started whole from its row, as its header's Shuffle starts it. */
    PLAYBACK(endToStart = SHUFFLE),
    ;

    /**
     * A swipe towards the row's end starts what it holds: music right after what plays, while anything is in the player - else
     * now. What [startsWithVideo] is watched now, carried on from where it was left: a video is never queued behind the music.
     */
    fun startToEnd(hasPlayback: Boolean, startsWithVideo: Boolean): OptionsAction = if (hasPlayback && !startsWithVideo) PLAY_NEXT else PLAY
}

/**
 * The swipe actions a list gives the row for [target], as [swipe] lays them out. A side whose action
 * [target] disables - a playlist with no tracks has nothing to play - holds back, as its sheet greys it out.
 */
@Composable
internal fun rememberOptionsSwipeActions(swipe: OptionsSwipe, actions: OptionsActions, target: OptionsTarget): SwipeActions {
    val hasPlayback by actions.viewModel.hasPlayback.collectAsStateWithLifecycle()
    // Known from the row where it can be; a playlist of both is looked into, and plays its music next meanwhile.
    val startsWithVideo by produceState(target.startsWithVideo ?: false, actions, target) {
        if (target.startsWithVideo == null) value = actions.viewModel.startsWithVideo(target)
    }
    return remember(swipe, actions, target, hasPlayback, startsWithVideo) {
        swipe.toSwipeActions(hasPlayback, startsWithVideo, disabled = target.disabledActions()) { action -> actions.perform(target, action) }
    }
}

/**
 * The swipe actions a list gives the row for the collection [parent] names, when the row has no
 * [OptionsTarget] of its own - Most played. See [OptionsActions.perform].
 */
@Composable
internal fun rememberOptionsSwipeActions(swipe: OptionsSwipe, actions: OptionsActions, parent: PlaybackParent): SwipeActions {
    val hasPlayback by actions.viewModel.hasPlayback.collectAsStateWithLifecycle()
    val startsWithVideo by produceState(false, actions, parent) { value = actions.viewModel.startsWithVideo(parent) }
    return remember(swipe, actions, parent, hasPlayback, startsWithVideo) {
        swipe.toSwipeActions(hasPlayback, startsWithVideo) { action -> actions.perform(parent, action) }
    }
}

private fun OptionsSwipe.toSwipeActions(
    hasPlayback: Boolean,
    startsWithVideo: Boolean,
    disabled: Set<OptionsAction> = emptySet(),
    perform: (OptionsAction) -> Unit,
): SwipeActions {
    fun swipeActionOf(action: OptionsAction) =
        action.takeUnless { it in disabled }?.let { SwipeAction(it.icon, it.swipeTone) { perform(it) } }
    return SwipeActions(startToEnd = swipeActionOf(startToEnd(hasPlayback, startsWithVideo)), endToStart = swipeActionOf(endToStart))
}

/** What an action is revealed on: the primary colour for the one a row mostly swipes for, danger for what takes something away. */
private val OptionsAction.swipeTone: SwipeActionTone
    get() = when (this) {
        PLAY, PLAY_NEXT -> SwipeActionTone.Primary
        DELETE, DELETE_FROM_DEVICE, REMOVE_FROM_PLAYLIST, REMOVE_FROM_RECENTLY_PLAYED, REMOVE_FROM_MOST_PLAYED, EXCLUDE ->
            SwipeActionTone.Danger
        else -> SwipeActionTone.Secondary
    }
