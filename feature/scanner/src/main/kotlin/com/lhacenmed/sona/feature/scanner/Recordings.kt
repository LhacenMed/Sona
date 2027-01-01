package com.lhacenmed.sona.feature.scanner

import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.UnknownNames

/** Formats only phones' voice recorders write. */
private val VoiceFormats = setOf("amr", "awb", "3ga", "qcp")

/**
 * The folders recorders and messengers keep recordings in, their names written without spaces, dashes and case: Android's own
 * `Recordings`, `Voice Recorder`, `sound_recorder`, `Call`, `call_rec`, `WhatsApp Voice Notes`, `Telegram Audio`. Never `Records`,
 * which is as well a shelf of music, nor `WhatsApp Audio`, where the songs people send each other are.
 */
private val RecordingFolder = Regex("""(.*(voice|sound|audio|call|phone))?(record(ing|er)s?|record|rec)|.*voice(note|memo|message|mail)s?|telegramaudio|calls?""")

/** Who recorders say recorded: themselves - "Voice Recorder" - or, as Android's own did, "Your recordings". */
private val RecorderArtist = Regex("""(your|my)?(voice|sound|audio|call)?(recordings?|recorders?)|voice(note|memo|message)s?""")

private val Separators = Regex("""[\s_-]+""")

private const val DATE = """\d{4}[-.]?\d{2}[-.]?\d{2}"""

/** What follows a recording's name: nothing, or its number or date and whatever comes after that. */
private const val COUNTED = """([ _-]*\(?\d.*)?"""

/** What recorders and messengers name a recording when no one does, whatever folder it is in. */
private val RecordingNames = listOf(
    // WhatsApp's voice messages, and those forwarded - the songs sent on it are AUD too, but never opus.
    """ptt-\d{8}-wa\d+.*""",
    """aud-\d{8}-wa\d+.*\.opus""",
    // Signal's, Messenger's, and Telegram's as it saves them.
    """signal-$DATE.*""",
    """audio(clip|record)-\d.*""",
    """audio[ _-]$DATE.*""",
    // Recorders': "Recording 12", "New Recording 4", "Voice recording_2024", "REC_0001", "Call recording Amina_240101".
    """((my|new) )?((voice|sound|audio|phone) ?)?recording$COUNTED""",
    """((voice|sound|audio|phone)[ _-]?)?(record|rec)[ _-]*\(?\d.*""",
    """call[ _-]?rec(ord(ing)?)?([ _-].*)?""",
    """voice[ _-]?(note|memo|message|mail)$COUNTED""",
    // Samsung's "Voice 001", in the languages the app speaks too - by number alone, as a song can start with the word.
    """(voice|voz|voix|صوت)[ _-]?\d{3}[\d _.-]*""",
    """(تسجيل( صوتي| مكالمة)?|grabaci[oó]n( de voz)?|nota de voz|enregistrement( vocal)?|m[ée]mo vocal)$COUNTED""",
    // Nothing but the moment it was recorded at.
    """$DATE[ _-]\d{2}[-.:]?\d{2}[-.:]?\d{2}""",
).map(::Regex)

/**
 * Whether this is someone's recording - a voice message, a voice memo, a recorded call - rather than music. Each file is judged on
 * its own, never a folder whole: one that names its artist is music wherever it is, and one that does not is a recording only by its
 * format, by the name recorders give, or by a folder only recordings are kept in.
 *
 * shortcut: a recording renamed by hand and moved elsewhere passes for a song, until its sound itself is looked at.
 */
internal fun Track.isRecording(): Boolean {
    if (isVideo) return false
    if (artist != UnknownNames.ARTIST && !RecorderArtist.matches(artist.folded())) return false
    val file = path.substringAfterLast('/').lowercase()
    val name = file.substringBeforeLast('.').trim()
    return file.substringAfterLast('.', "") in VoiceFormats ||
        RecordingNames.any { it.matches(name) || it.matches(file) } ||
        path.substringBeforeLast('/', "").split('/').any { RecordingFolder.matches(it.folded()) }
}

private fun String.folded(): String = lowercase().replace(Separators, "")
