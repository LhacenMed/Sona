package com.lhacenmed.sona.feature.playback

import android.net.Uri
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val LENGTH_SECONDS = 60
private const val LEFT_AT_MS = 20_000L

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayOnAsTest {

    @get:Rule val folder = TemporaryFolder()

    private lateinit var player: ExoPlayer
    private val said = mutableListOf<String>()

    @Before
    fun makePlayer() {
        player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        player.setShuffleOrder(QueueShuffleOrder { count -> (0 until count).toList() })
    }

    @After
    fun release() = player.release()

    /** Said to have ended, a video is marked watched: however the queue repeats or is shuffled, one still being watched never is. */
    @Test
    fun `an item becomes another at the same moment, never ended nor started over on the way`() {
        for (repeat in listOf(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ONE)) for (shuffled in listOf(false, true)) for (count in listOf(1, 3)) {
            start(repeat, shuffled, count)
            player.playOnAs(0, item("saved"))
            settle()
            val how = "repeat $repeat, shuffled $shuffled, $count queued: $said"
            assertEquals(how, "saved", player.currentMediaItem?.mediaId)
            assertEquals(how, LEFT_AT_MS, player.currentPosition)
            assertEquals(how, count, player.mediaItemCount)
            assertFalse(how, "state${Player.STATE_ENDED}" in said)
            assertEquals(how, listOf("left:download@$LEFT_AT_MS->$LEFT_AT_MS"), said.filter { it.startsWith("left:") })
        }
    }

    @Test
    fun `an item not playing becomes another in its place`() {
        start(Player.REPEAT_MODE_OFF, shuffled = false, count = 3)
        player.playOnAs(1, item("saved"))
        settle()
        assertEquals(listOf("download", "saved", "other2"), List(3) { player.getMediaItemAt(it).mediaId })
        assertEquals("download", player.currentMediaItem?.mediaId)
    }

    private fun start(repeat: Int, shuffled: Boolean, count: Int) {
        player.removeListener(listener)
        player.stop()
        player.clearMediaItems()
        player.repeatMode = repeat
        player.shuffleModeEnabled = shuffled
        player.setMediaItems(List(count) { item(if (it == 0) "download" else "other$it") }, 0, LEFT_AT_MS)
        player.prepare()
        settle()
        said.clear()
        player.addListener(listener)
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) { said += "state$playbackState" }
        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            said += "left:${oldPosition.mediaItem?.mediaId}@${oldPosition.positionMs}->${newPosition.positionMs}"
        }
    }

    /** Lets the player do all it was asked, on its own thread and this one. */
    private fun settle() = repeat(40) {
        Thread.sleep(5)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun item(name: String): MediaItem = MediaItem.Builder().setMediaId(name).setUri(Uri.fromFile(silence(name))).build()

    /** A minute of silence as a WAV file, which needs no decoder. */
    private fun silence(name: String): File = File(folder.root, "$name.wav").also { file ->
        if (file.exists()) return@also
        val size = LENGTH_SECONDS * 8_000 * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(8_000).putInt(16_000).putShort(2).putShort(16).put("data".toByteArray()).putInt(size)
        file.writeBytes(header.array() + ByteArray(size))
    }
}
