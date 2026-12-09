package com.lhacenmed.sona.feature.playback

import androidx.media3.common.Metadata
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.google.common.collect.ImmutableList
import com.lhacenmed.sona.core.datastore.VolumeLevelling
import org.junit.Assert.assertEquals
import org.junit.Test

class VolumeLevelTest {

    @Test
    fun `reads ID3 and Vorbis gains, R128 against ReplayGain's reference`() {
        val id3 = Metadata(
            TextInformationFrame("TXXX", "REPLAYGAIN_TRACK_GAIN", ImmutableList.of("-6.54 dB")),
            TextInformationFrame("TXXX", "replaygain_album_gain", ImmutableList.of("+2,10 dB")),
        )
        assertEquals(ReplayGain(-6.54f, 2.1f), id3.replayGain())

        val opus = Metadata(VorbisComment("R128_TRACK_GAIN", "-512"))
        assertEquals(ReplayGain(3f, null), opus.replayGain())

        assertEquals(ReplayGain.NONE, (null as Metadata?).replayGain())
    }

    @Test
    fun `levels by the tag asked for, never louder than the file`() {
        val gain = ReplayGain(trackDb = -20f, albumDb = 6f)
        assertEquals(1f, levelledVolume(gain, VolumeLevelling.OFF, preAmpDb = 0, playsAlbum = false))
        assertEquals(0.1f, levelledVolume(gain, VolumeLevelling.TRACK, preAmpDb = 0, playsAlbum = false), 0.001f)
        assertEquals(1f, levelledVolume(gain, VolumeLevelling.ALBUM, preAmpDb = 0, playsAlbum = false))
        assertEquals(0.1f, levelledVolume(gain, VolumeLevelling.AUTO, preAmpDb = 0, playsAlbum = false), 0.001f)
        assertEquals(1f, levelledVolume(gain, VolumeLevelling.AUTO, preAmpDb = 0, playsAlbum = true))
        assertEquals(1f, levelledVolume(gain, VolumeLevelling.TRACK, preAmpDb = 20, playsAlbum = false))
        assertEquals(1f, levelledVolume(ReplayGain.NONE, VolumeLevelling.TRACK, preAmpDb = -10, playsAlbum = false))
    }
}
