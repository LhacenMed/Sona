package com.lhacenmed.sona.feature.video.subtitle

import com.lhacenmed.sona.feature.playback.MediaTrack
import java.io.File
import java.util.Locale

/** Where a subtitle file a video can show comes from. */
internal enum class SubtitleFileKind {
    /** Picked by the user, its copy kept by Sona - one to a video. */
    ATTACHED,

    /** Lying beside the video, as `Film.ar.srt` beside `Film.mkv`. */
    BESIDE,

    /** Added by Sona in a language - got from the video's page, or translated from its own - one to a language, named by it. */
    TRANSLATION,
}

/** A subtitle file a video can show - see [SubtitleFileKind]. */
internal data class SubtitleFile(
    val file: File,
    /** What it is called to the user. */
    val name: String,
    val language: String?,
    val kind: SubtitleFileKind,
    /** When it last changed, so a file replaced under the same name is read again. */
    val modifiedAt: Long,
)

/** Where the lines a video shows come from. */
internal sealed interface SubtitleSource {
    data object Off : SubtitleSource

    /** Nothing chosen: the player shows what the file itself asks to be shown, as a forced track. */
    data object PlayerDefault : SubtitleSource

    data class FromFile(val subtitle: SubtitleFile) : SubtitleSource

    data class Embedded(val track: MediaTrack) : SubtitleSource
}

private const val CHOICE_OFF = "off"
private const val CHOICE_ATTACHED = "attached"
private const val CHOICE_FILE_PREFIX = "file:"
private const val CHOICE_TRACK_PREFIX = "track:"

/** A translation, by its language rather than its file: a video's id, in its file's name, is not the same on another device. */
private const val CHOICE_TRANSLATION_PREFIX = "translation:"

/** How this choice is kept with its video - see [com.lhacenmed.sona.core.model.VideoSubtitle.choice]. */
internal val SubtitleSource.storedChoice: String?
    get() = when (this) {
        SubtitleSource.Off -> CHOICE_OFF
        SubtitleSource.PlayerDefault -> null
        is SubtitleSource.FromFile -> when (subtitle.kind) {
            SubtitleFileKind.ATTACHED -> CHOICE_ATTACHED
            SubtitleFileKind.BESIDE -> CHOICE_FILE_PREFIX + subtitle.file.name
            SubtitleFileKind.TRANSLATION -> CHOICE_TRANSLATION_PREFIX + subtitle.language
        }
        is SubtitleSource.Embedded -> "$CHOICE_TRACK_PREFIX${track.groupIndex}:${track.trackIndex}"
    }

/**
 * What a video shows: what the user picked for it, while that is still there - a file can be gone since. Otherwise
 * decided the way a series should carry on, nothing while the user last turned them off, and else its attached file,
 * a file beside it in [language], a translation into [language], any file beside it, or its own track in [language] -
 * by the language last picked.
 */
internal fun chooseSubtitleSource(
    choice: String?,
    attached: SubtitleFile?,
    sideFiles: List<SubtitleFile>,
    translations: List<SubtitleFile>,
    tracks: List<MediaTrack>,
    isOn: Boolean,
    language: String?,
): SubtitleSource {
    val picked = when {
        choice == CHOICE_OFF -> SubtitleSource.Off
        choice == CHOICE_ATTACHED -> attached?.let(SubtitleSource::FromFile)
        choice == null -> null
        choice.startsWith(CHOICE_FILE_PREFIX) -> {
            val name = choice.removePrefix(CHOICE_FILE_PREFIX)
            sideFiles.firstOrNull { it.file.name == name }?.let(SubtitleSource::FromFile)
        }
        choice.startsWith(CHOICE_TRANSLATION_PREFIX) -> {
            val language = choice.removePrefix(CHOICE_TRANSLATION_PREFIX)
            translations.firstOrNull { it.language == language }?.let(SubtitleSource::FromFile)
        }
        choice.startsWith(CHOICE_TRACK_PREFIX) -> {
            val key = choice.removePrefix(CHOICE_TRACK_PREFIX)
            tracks.firstOrNull { "${it.groupIndex}:${it.trackIndex}" == key }?.let(SubtitleSource::Embedded)
        }
        else -> null
    }
    if (picked != null) return picked
    if (!isOn) return SubtitleSource.Off
    val file = attached
        ?: sideFiles.firstOrNull { isSameLanguage(it.language, language) }
        ?: translations.firstOrNull { isSameLanguage(it.language, language) }
        ?: sideFiles.firstOrNull()
    if (file != null) return SubtitleSource.FromFile(file)
    val track = tracks.firstOrNull { !it.isForced && isSameLanguage(it.language, language) }
    return track?.let(SubtitleSource::Embedded) ?: SubtitleSource.PlayerDefault
}

/** Whether two language codes name one language, whichever form each is in - "ar", "ara", "ar-EG". */
internal fun isSameLanguage(first: String?, second: String?): Boolean {
    if (first == null || second == null) return false
    return first.iso3Language() == second.iso3Language()
}

private fun String.iso3Language(): String {
    val primary = substringBefore('-').substringBefore('_').lowercase(Locale.ROOT)
    return runCatching { Locale.forLanguageTag(primary).isO3Language }.getOrDefault(primary)
}
