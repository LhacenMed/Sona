package com.lhacenmed.sona.core.common.lifecycle

import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withTimeoutOrNull

/** The longest anything waits for the app to open and be left alone. */
private val LongestOpening = 10.seconds

/** How long the app goes untouched before it is: whatever the last touch opened is there by then, and closed again if only looked at. */
private val Quiet = 3.seconds

/**
 * The app coming to the screen, for what the process starts that the first screen does not need - the player, the widgets, the
 * finders of what is missing online: run with the first frames, they took the processor and the main thread from them, and the
 * opening stood still - and run right after it, they held up what the first tap opened. They wait for [awaitOver] instead.
 *
 * A process started for anything else - a media button, a widget, work in the background - has no opening, and nothing waits.
 */
object AppOpening {
    private val isOver = MutableStateFlow(false)
    private val touches = MutableStateFlow(0)

    /** Whether the process was started to open the app, and it is not open yet. */
    val isUnderWay: Boolean get() = !isOver.value

    /** Tells what the process was started for, as it starts: the app is opened only by a process in front. */
    fun start() {
        val process = RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        isOver.value = process.importance > RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    /** The first screen is there, and still. */
    fun end() {
        isOver.value = true
    }

    /** The app is touched. */
    fun onTouched() {
        touches.value++
    }

    /** Returns once the app is open and left alone for a moment - at once where it was open already, or is not being opened. */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun awaitOver() {
        if (isOver.value) return
        withTimeoutOrNull(LongestOpening) {
            isOver.first { it }
            touches.mapLatest { delay(Quiet) }.first()
        }
    }
}
