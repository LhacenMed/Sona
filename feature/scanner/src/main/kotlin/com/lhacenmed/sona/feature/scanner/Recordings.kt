package com.lhacenmed.sona.feature.scanner

import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.database.entity.FileTagsEntity
import com.lhacenmed.sona.core.model.RecordingReason
import com.lhacenmed.sona.core.model.UnknownNames

/** Formats only phones' voice recorders write. */
private val VoiceFormats = setOf("amr", "awb", "3ga", "qcp")

/**
 * The folders recorders keep recordings in, their names written without spaces, dashes and case: Android's own `Recordings`,
 * `Voice Recorder`, `sound_recorder`. Never `Records`, which is as well a shelf of music.
 */
private val RecordingFolder = Regex("""(.*(voice|sound|audio|phone))?(record(ing|er)s?|record|rec)|.*voicememos?""")

/** Where phones keep calls: `Call`, `call_rec`, `Call Recordings`. */
private val CallFolder = Regex("""calls?|.*call(record(ing|er)?s?|rec)""")

/** Where messengers keep voice messages: `WhatsApp Voice Notes`, `Telegram Audio` - never `WhatsApp Audio`, where the songs people send are. */
private val MessageFolder = Regex(""".*voice(note|message|mail)s?|telegramaudio""")

/** Who recorders say recorded: themselves - "Voice Recorder" - or, as Android's own did, "Your recordings". */
private val RecorderArtist = Regex("""(your|my)?(voice|sound|audio|call)?(recordings?|recorders?)|voice(note|memo|message)s?""")

private val Separators = Regex("""[\s_-]+""")

private const val DATE = """\d{4}[-.]?\d{2}[-.]?\d{2}"""

/** What follows a recording's name: nothing, or its number or date and whatever comes after that. */
private const val COUNTED = """([ _-]*\(?\d.*)?"""

/** What messengers name a voice message when no one does, whatever folder it is in. */
private val MessageNames = listOf(
    // WhatsApp's voice messages, and those forwarded - the songs sent on it are AUD too, but never opus.
    """ptt-\d{8}-wa\d+.*""",
    """aud-\d{8}-wa\d+.*\.opus""",
    // Signal's, Messenger's, and Telegram's as it saves them.
    """signal-$DATE.*""",
    """audio(clip|record)-\d.*""",
    """audio[ _-]$DATE.*""",
    """voice[ _-]?(note|message|mail)$COUNTED""",
    """(nota de voz|m[ée]mo vocal)$COUNTED""",
).map(::Regex)

private val CallNames = listOf("""call[ _-]?rec(ord(ing)?)?([ _-].*)?""", """تسجيل مكالمة$COUNTED""").map(::Regex)

/** What recorders do: "Recording 12", "New Recording 4", "Voice recording_2024", "REC_0001". */
private val MemoNames = listOf(
    """((my|new) )?((voice|sound|audio|phone) ?)?recording$COUNTED""",
    """((voice|sound|audio|phone)[ _-]?)?(record|rec)[ _-]*\(?\d.*""",
    """voice[ _-]?memo$COUNTED""",
    // Samsung's "Voice 001", in the languages the app speaks too - by number alone, as a song can start with the word.
    """(voice|voz|voix|صوت)[ _-]?\d{3}[\d _.-]*""",
    """(تسجيل( صوتي)?|grabaci[oó]n( de voz)?|enregistrement( vocal)?)$COUNTED""",
    // Nothing but the moment it was recorded at.
    """$DATE[ _-]\d{2}[-.:]?\d{2}[-.:]?\d{2}""",
).map(::Regex)

/** The messengers' own folders, and the names they give what is sent on them. */
private val MessengerFolder = Regex("""(com\.)?(whatsapp|telegram|signal|viber|messenger|imo|wechat|snapchat|discord|instagram|facebook).*""")
private val SentName = Regex("""(aud|ptt)-\d{8}-wa\d+.*""")

/** Music is never kept in fewer samples a second than this, and voices sent on a messenger mostly are. */
private const val VOICE_SAMPLE_RATE = 16_000

/** Nor often in these, one channel of few kilobits: speech, or an old or much squeezed song - which only who has it can say. */
private const val DOUBTFUL_SAMPLE_RATE = 24_000
private const val DOUBTFUL_BITRATE = 48

/** A voice message is seldom longer: what is, in the same quality, may be a lecture or a recitation someone listens to. */
private const val LONGEST_MESSAGE_MS = 5 * 60_000L

/**
 * What tells this is someone's recording - a voice message, a voice memo, a recorded call - rather than music; null for what is
 * music, or may be. Each file is judged on its own, never a folder whole: one that names its artist is music wherever it is, and
 * one that does not is a recording only by its format, by the name recorders give, by a folder only recordings are kept in - or,
 * sent on a messenger and saying nothing of itself in its [tags], by a quality only voices are kept in.
 */
internal fun Track.recordingReason(tags: FileTagsEntity? = null): RecordingReason? {
    if (isVideo || isCredited()) return null
    val file = path.substringAfterLast('/').lowercase()
    val name = file.substringBeforeLast('.').trim()
    fun List<Regex>.name() = any { it.matches(name) || it.matches(file) }
    val folders = path.substringBeforeLast('/', "").split('/').map { it.folded() }
    return when {
        MessageNames.name() || folders.any(MessageFolder::matches) -> RecordingReason.VOICE_MESSAGE
        CallNames.name() || folders.any(CallFolder::matches) -> RecordingReason.CALL
        MemoNames.name() || folders.any(RecordingFolder::matches) || file.substringAfterLast('.', "") in VoiceFormats -> RecordingReason.VOICE_MEMO
        tags != null && !tags.isNamed && tags.sampleRate in 1..VOICE_SAMPLE_RATE && durationMs <= LONGEST_MESSAGE_MS && isFromMessenger() -> RecordingReason.VOICE_QUALITY
        else -> null
    }
}

/**
 * Whether this may be a recording, though nothing makes it sure: it says nothing of itself, and was sent on a messenger, or is kept
 * as voices often are. Asked about, never hidden.
 */
internal fun Track.isMaybeRecording(tags: FileTagsEntity): Boolean =
    !isVideo && !isCredited() && !tags.isNamed &&
        (isFromMessenger() || tags.sampleRate in 1..DOUBTFUL_SAMPLE_RATE || tags.channels == 1 && tags.bitrate in 1..DOUBTFUL_BITRATE)

/** Whether it names who made it - a recorder naming itself aside. */
private fun Track.isCredited(): Boolean = artist != UnknownNames.ARTIST && !RecorderArtist.matches(artist.folded())

private fun Track.isFromMessenger(): Boolean =
    SentName.matches(path.substringAfterLast('/').lowercase()) || path.split('/').any { MessengerFolder.matches(it.folded()) }

private fun String.folded(): String = lowercase().replace(Separators, "")
