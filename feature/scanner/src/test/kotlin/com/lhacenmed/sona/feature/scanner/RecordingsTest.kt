package com.lhacenmed.sona.feature.scanner

import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.UnknownNames
import org.junit.Assert.assertEquals
import org.junit.Test

class RecordingsTest {

    private fun isRecording(path: String, artist: String = UnknownNames.ARTIST, isVideo: Boolean = false) = Track(
        id = 1, mediaStoreId = 1, title = "", artist = artist, artistId = 1, album = "", albumId = 1, genre = null, genreId = null,
        path = "/storage/emulated/0/$path", folderPath = "", durationMs = 1, trackNumber = null, discNumber = null, year = null,
        dateAddedSeconds = 1, coverArtUri = null, isManuallyScanned = false, isVideo = isVideo,
    ).isRecording()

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
}
