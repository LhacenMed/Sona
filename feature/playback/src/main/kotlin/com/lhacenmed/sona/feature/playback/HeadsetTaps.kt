package com.lhacenmed.sona.feature.playback

import android.view.KeyEvent
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val MAX_TAPS = 3

/**
 * Counts the taps of a wired headset's one button: those within [windowMs] of each other are told to [onTaps] together, once
 * no more can come. media3 counts to two alone, and takes a third for a tap of its own.
 */
internal class HeadsetTaps(
    private val scope: CoroutineScope,
    private val windowMs: Long,
    private val onTaps: (Int) -> Unit,
) {
    private var taps = 0
    private var wait: Job? = null

    fun tap() {
        wait?.cancel()
        if (++taps == MAX_TAPS) {
            flush()
        } else {
            wait = scope.launch {
                delay(windowMs.milliseconds)
                flush()
            }
        }
    }

    /** Tells the taps so far, waiting for no more. */
    fun flush() {
        wait?.cancel()
        val counted = taps
        taps = 0
        if (counted > 0) onTaps(counted)
    }
}

/**
 * Whether this press is a wired headset's button, by jack or USB-C. Bluetooth's and the system's own controls send a bare
 * event, no device and no flags - Bluetooth earphones tell taps apart themselves, and are left to media3.
 */
internal val KeyEvent.isWiredHeadsetTap: Boolean
    get() = keyCode == KeyEvent.KEYCODE_HEADSETHOOK ||
        keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && (deviceId != -1 || flags != 0)
