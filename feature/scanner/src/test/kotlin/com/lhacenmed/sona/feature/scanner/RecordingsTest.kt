package com.lhacenmed.sona.feature.scanner

import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.database.entity.FileTagsEntity
import com.lhacenmed.sona.core.model.RecordingReason
import com.lhacenmed.sona.core.model.UnknownNames
import org.junit.Assert.assertEquals
import org.junit.Test

class RecordingsTest {

    private fun track(path: String, artist: String = UnknownNames.ARTIST, isVideo: Boolean = false, durationMs: Long = 22_000) = Track(
        id = 1, mediaStoreId = 1, title = "", artist = artist, artistId = 1, album = "", albumId = 1, genre = null, genreId = null,
        path = "/storage/emulated/0/$path", folderPath = "", durationMs = durationMs, trackNumber = null, discNumber = null, year = null,
        dateAddedSeconds = 1, coverArtUri = null, isManuallyScanned = false, isVideo = isVideo,
    )

    private fun isRecording(path: String, artist: String = UnknownNames.ARTIST, isVideo: Boolean = false) = track(path, artist, isVideo).recordingReason() != null

    private fun tags(isNamed: Boolean, sampleRate: Int, channels: Int = 1, bitrate: Int = 32) =
        FileTagsEntity("", 0, year = null, albumArtist = null, isNamed, sampleRate, channels, bitrate)

    @Test
    fun `recordings are told by their folder, name or format`() {
        val missed = listOf(
            "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/202401/PTT-20240101-WA0001.opus",
            "WhatsApp Business/Media/WhatsApp Business Voice Notes/note.opus",
            "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio/AUD-20240101-WA0003.opus",
            "Download/PTT-20240101-WA0001 (1).opus",
            "Telegram/Telegram Audio/5_6012345678.ogg",
            "Download/audio_2024-01-01_12-00-00.ogg",
            "Music/signal-2024-01-01-12-00-00-123.aac",
            "Download/audioclip-1609459200000-1234.mp3",
            "Recordings/Voice Recorder/Meeting with Amina.m4a",
            "Voice Recorder/Lecture.m4a",
            "MIUI/sound_recorder/call_rec/Mum(0600000000)_20240101120000.mp3",
            "Music/Recordings/Standard Recordings/Interview.mp3",
            "Music/Sound Recorder/Call Recorder/0600000000.mp3",
            "Call/Amina_240101.m4a",
            "EasyVoiceRecorder/My recording 3.m4a",
            "Music/Recording 12.m4a",
            "Music/New Recording 4.m4a",
            "Music/REC_0001.wav",
            "Music/Voice 001.m4a",
            "Music/Voice_240101_120000.m4a",
            "Music/Call recording Amina_240101_120000.m4a",
            "Sounds/20240101_120000.m4a",
            "Download/memo.amr",
            "Music/تسجيل صوتي 5.m4a",
            "Music/Grabación 2.m4a",
            "Music/Enregistrement vocal 7.m4a",
        ).filterNot { isRecording(it) }
        assertEquals(emptyList<String>(), missed)
        assertEquals(true, isRecording("Music/x.m4a".replace("Music", "Recordings"), artist = "Voice Recorder"))
        assertEquals(true, isRecording("Recordings/x.3gpp", artist = "Your recordings"))
    }

    @Test
    fun `music is left alone, whoever sent it and wherever it is`() {
        val hidden = listOf(
            // Songs sent on WhatsApp, tagged or not.
            "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio/AUD-20240101-WA0003.mp3",
            "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio/AUD-20240101-WA0004.m4a",
            "Music/Records/Side A.mp3",
            "Music/Def Jam Records/01.mp3",
            "Music/Record Store Day/01.mp3",
            "Music/The Voice/Winner.mp3",
            "Music/Voices.mp3",
            "Music/Voice 2.mp3",
            "Music/Voice of the Beehive.mp3",
            "Music/Recorded in Paris.mp3",
            "Music/Record.mp3",
            "Music/Call Me.mp3",
            "Music/Callum/Song.mp3",
            "Music/Recovery/Not Afraid.mp3",
            "Music/Audio.mp3",
            "Music/1999.mp3",
            "Music/صوت الحب.mp3",
            "Download/01 - Track 1.mp3",
            "Podcasts/2024-01-01 Episode.mp3",
        ).filter { isRecording(it) }
        assertEquals(emptyList<String>(), hidden)
        assertEquals(false, isRecording("Recordings/Come On in My Kitchen.mp3", artist = "Robert Johnson"))
        assertEquals(false, isRecording("Music/Recording 1.mp3", artist = "Four Tet"))
        assertEquals(false, isRecording("Recordings/Screen.mp4", isVideo = true))
    }

    @Test
    fun `each says why`() {
        assertEquals(RecordingReason.VOICE_MESSAGE, track("x/PTT-20240101-WA0001.opus").recordingReason())
        assertEquals(RecordingReason.CALL, track("MIUI/sound_recorder/call_rec/Mum_20240101120000.mp3").recordingReason())
        assertEquals(RecordingReason.CALL, track("Music/Call recording Amina_240101.m4a").recordingReason())
        assertEquals(RecordingReason.VOICE_MEMO, track("Recordings/Voice 014.m4a").recordingReason())
    }

    @Test
    fun `a file sent with nothing to say what it is, is hidden in a voice's quality alone, and else asked about`() {
        val folder = "Android/media/com.whatsapp/WhatsApp/accounts/1002/Media/WhatsApp Audio"
        val voice = tags(isNamed = false, sampleRate = 16_000)
        val song = tags(isNamed = false, sampleRate = 44_100, channels = 2, bitrate = 128)
        val sent = track("$folder/AUD-20260425-WA0006.mp3")
        assertEquals(RecordingReason.VOICE_QUALITY, sent.recordingReason(voice))
        assertEquals(null, sent.recordingReason(song))
        assertEquals(true, sent.isMaybeRecording(song))
        // As long as a recitation, it is not hidden however it is kept.
        val long = track("$folder/AUD-20260425-WA0007.mp3", durationMs = 20 * 60_000)
        assertEquals(null, long.recordingReason(voice))
        assertEquals(true, long.isMaybeRecording(voice))
        // Saying what it is, or who made it, it is music - and is not asked about.
        val titled = tags(isNamed = true, sampleRate = 16_000)
        assertEquals(null, sent.recordingReason(titled))
        assertEquals(false, sent.isMaybeRecording(titled))
        assertEquals(false, track("$folder/AUD-20261225-WA0005.m4a", artist = "باسل مؤنس").isMaybeRecording(song))
        // An old song of few samples kept among the music is asked about, never hidden; a good one is not.
        assertEquals(null, track("Music/Old song.mp3").recordingReason(voice))
        assertEquals(true, track("Music/Old song.mp3").isMaybeRecording(voice))
        assertEquals(false, track("Music/Song.mp3").isMaybeRecording(song))
    }
}
