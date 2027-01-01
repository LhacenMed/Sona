package com.lhacenmed.sona.feature.playback

import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SavedQueueTest {

    /** Shown before there is a player, the queue must not change as the player takes it over. */
    @Test
    fun `a saved queue is said as the player says it once it holds it`() {
        // A song twice, as a queue may have it.
        val items = listOf(5L, 7L, 5L, 9L).map { MediaItem.Builder().setMediaId(it.toString()).setUri("file:///$it.mp3").build() }
        val order = intArrayOf(2, 0, 3, 1)
        val saved = SavedQueue(items, currentIndex = 1, startPositionMs = 0, shuffleOrder = order)
        val player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        player.setMediaItems(items)
        player.setShuffleOrder(DefaultShuffleOrder(order, 0))

        assertEquals(player.queueEntries(), saved.entries(isShuffled = false))
        player.shuffleModeEnabled = true
        assertEquals(player.queueEntries(), saved.entries(isShuffled = true))
        assertEquals(listOf(2, 0, 3, 1), saved.entries(isShuffled = true).map { it.mediaItemIndex })
        player.release()
    }
}
