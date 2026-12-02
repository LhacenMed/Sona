package com.lhacenmed.sona.feature.playback

import com.lhacenmed.sona.core.model.RepeatCount
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The song playing repeated a count of times - the one record of it. [PlaybackService] puts it on the player and counts it
 * down as the song comes round; everything else only reads it, and starts or ends it through [PlaybackController].
 *
 * Changed on the main thread, as the player's callbacks are.
 */
@Singleton
class RepeatCounter @Inject constructor() {
    private val _count = MutableStateFlow<RepeatCount?>(null)

    /** The count under way - null while the song plays as the repeat mode says. */
    val count: StateFlow<RepeatCount?> = _count.asStateFlow()

    /** Has the song playing repeat as [count] says - or, null, as the repeat mode says again. */
    internal fun set(count: RepeatCount?) {
        _count.value = count
    }

    /**
     * The player moved on: the same song coming round again - [isRepeat] - counts down, and anything else, another song or
     * the queue changed under it, ends the count.
     */
    internal fun onTransition(isRepeat: Boolean) {
        _count.value = if (isRepeat) _count.value?.next() else null
    }

    /** Paused at the end of its last time: the count is done. */
    internal fun onPausedAtEnd() {
        if (_count.value?.pausesAtEnd == true) _count.value = null
    }
}
