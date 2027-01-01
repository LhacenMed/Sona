package com.lhacenmed.sona.core.downloader

import com.lhacenmed.sona.core.downloader.sites.languageTagOf
import com.lhacenmed.sona.core.model.DownloadKind
import org.json.JSONArray
import org.json.JSONObject

/** One way a link can be downloaded - a format of its own, as yt-dlp lists them. */
data class MediaFormat(
    /** Its id at its site - YouTube's itag - which picks it. */
    val id: String,
    val extension: String,
    /** Null for a format with no picture. */
    val height: Int?,
    val fps: Int?,
    val videoCodec: String?,
    val audioCodec: String?,
    val bitrateKbps: Int?,
    /** How large it is - estimated where [isSizeApproximate]. Null where its site says nothing. */
    val sizeBytes: Long?,
    val isSizeApproximate: Boolean,
    /** Where it is fetched from in one piece, over plain HTTPS - null for one yt-dlp has to assemble. */
    val directUrl: String?,
    val headers: Map<String, String>,
    /** Which of the video's sounds it holds, where its site names one. */
    val audioTrack: AudioTrack? = null,
    /** Whether it is a sound with no picture - what yt-dlp's `ba` takes. */
    val isSoundAlone: Boolean = false,
) {
    /** Whether it has a picture - whose height a site may not say, as a media file's own link does not. */
    val hasVideo: Boolean get() = videoCodec != null
    val hasAudio: Boolean get() = audioCodec != null

    /** Whether it is sound or picture: what a player plays, the library holds, and tags are written into. */
    val isMedia: Boolean get() = hasVideo || hasAudio
}

/** What a sound of a video is: the one recorded, one dubbed into another language, one its site says no more of, or one describing what is seen. */
enum class AudioTrackKind { ORIGINAL, DUBBED, OTHER, DESCRIPTIVE }

/**
 * One of a video's sounds: its [language] as its site names it - yt-dlp's, "es", and "en-desc" for one that describes - and
 * what it is. Both readers mark which is which as yt-dlp does, by its `language_preference`.
 */
data class AudioTrack(val language: String, val kind: AudioTrackKind)

/** One video a playlist or channel holds. */
data class PlaylistEntry(
    val id: String,
    val url: String,
    val title: String,
    val uploader: String?,
    val durationSeconds: Long?,
    val thumbnailUrl: String?,
)

/** What a link leads to: one video, with every way to download it, or a playlist, with its [entries]. */
data class MediaInfo(
    val id: String?,
    val title: String,
    val uploader: String?,
    val durationSeconds: Long?,
    val thumbnailUrl: String?,
    /** The site, as yt-dlp names it - Youtube, Soundcloud. */
    val site: String?,
    val formats: List<MediaFormat>,
    /** Null for one video. */
    val entries: List<PlaylistEntry>?,
    /** The song's own title and artist, where its site knows them - YouTube Music's. */
    val track: String?,
    val artist: String?,
    val year: String?,
    val chaptersJson: String?,
    /** The codes of its captions made by people, as its read names them - see [captionsToEmbed]. */
    val madeCaptions: List<String> = emptyList(),
    /** The codes of its captions its site made - from the speech, and translated. */
    val automaticCaptions: List<String> = emptyList(),
    /** Whether its link serves a file that is not media - an archive, a document - saved as it is: see `FileLinks`. */
    val isFile: Boolean = false,
    /** Its own page, as its read names it - what a service that reads a site by its links is given. */
    val webpageUrl: String? = null,
    /** When it was uploaded, how often watched and liked, as its read gives them - see [videoStatsJsonOf]. */
    val statsJson: String? = null,
    /** The language of the sound yt-dlp would take by itself, where its read names one. */
    val language: String? = null,
    /** The page of whoever published it, and the picture they go by, where its read names them - see [MediaResolver.publisherPicture]. */
    val uploaderUrl: String? = null,
    val uploaderPicture: String? = null,
) {
    val isPlaylist: Boolean get() = entries != null

    /** Whether its link serves the song or the video itself, a file, rather than a page of it - see [FileLinks]. */
    val isFileLink: Boolean get() = formats.singleOrNull()?.id == FILE_FORMAT_ID

    /**
     * What it is downloaded as, [asked] for as one kind: a link is what it serves - a file as that file, whatever was asked,
     * and nothing else as a file.
     */
    fun kindFor(asked: DownloadKind): DownloadKind = when {
        isFile -> DownloadKind.FILE
        asked == DownloadKind.FILE -> DownloadKind.VIDEO
        else -> asked
    }

    /** How many chapters it has - what one file per chapter makes of it. */
    val chapterCount: Int get() = chaptersJson?.let { JSONArray(it).length() } ?: 0

    /** Whether it has captions - what downloading it with captions has to embed. */
    val hasCaptions: Boolean get() = madeCaptions.isNotEmpty() || automaticCaptions.isNotEmpty()

    /**
     * Whether its sounds are fetched apart from its picture, so several can be kept in one file. What a whole file says of its
     * language then counts for nothing: YouTube's 360p one says "en" of a sound recorded in "en-US".
     */
    val hasSoundsApart: Boolean get() = formats.any { it.isSoundAlone && it.audioTrack != null }

    /**
     * Its sounds where it has more than one, each language once - none where it has one. The first is the one downloaded unless
     * another is picked: the one recorded, else the one yt-dlp would take.
     */
    val audioTracks: List<AudioTrack>
        get() = formats.filter { it.isSoundAlone || !hasSoundsApart }.mapNotNull { it.audioTrack }
            .sortedWith(compareBy({ it.kind != AudioTrackKind.ORIGINAL }, { it.language != language }, { it.kind }))
            .distinctBy { it.language }.takeIf { it.size > 1 }.orEmpty()

    /** The language of the sound kept for [wanted]: the one it has in it, else its first - null where it has one sound. */
    fun audioLanguageFor(wanted: String?): String? = trackIn(wanted) ?: audioTracks.firstOrNull()?.language

    /** Those of the further sounds [wanted] it has, as it names them, each once - without the [first], or one like it. */
    fun furtherAudioLanguagesFor(wanted: List<String>, first: String?): List<String> =
        if (hasSoundsApart) wanted.mapNotNull(::trackIn).distinct() - setOfNotNull(first) else emptyList()

    /** Its own name for the sound in [wanted]: that very one, else one of the same language - "es-419" for "es". */
    private fun trackIn(wanted: String?): String? {
        if (wanted == null) return null
        val tracks = audioTracks
        if (tracks.any { it.language == wanted }) return wanted
        // One that describes what is seen is only ever taken where it is asked for.
        if (wanted.endsWith(DESCRIPTIVE_SUFFIX)) return null
        return tracks.firstOrNull { it.kind != AudioTrackKind.DESCRIPTIVE && spokenLanguageOf(it.language) == spokenLanguageOf(wanted) }?.language
    }
}

/** How yt-dlp ends the language of a sound that describes what is seen. */
private const val DESCRIPTIVE_SUFFIX = "-desc"

/** The language [code] is of, wherever it is spoken and however its site writes it: "es" for "es-MX", "he" for "iw". */
private fun spokenLanguageOf(code: String): String = languageTagOf(code).substringBefore('-').let { CurrentCodes[it] ?: it }

/**
 * A link, read: what it leads to, and the info JSON it was read into - yt-dlp's own format, whichever reader read it - which a
 * download is handed so as not to read the link again.
 */
class Extraction(
    val json: String,
    val info: MediaInfo,
    /**
     * Whether it holds all yt-dlp's own read would - false for NewPipe's, read without the watch page's data, whose Most
     * replayed graph and chapters a download adds: see [MediaResolver.resolveForDownload].
     */
    val isComplete: Boolean,
    /** When its stream addresses stop working - null where they do not say. */
    val expiresAt: Long?,
    /** Whether yt-dlp read it, rather than one of the app's own readers - see [MediaResolver.readAgain]. */
    val isYtDlps: Boolean,
) {
    fun isFresh(now: Long = System.currentTimeMillis()): Boolean = expiresAt == null || now < expiresAt
}

/** What yt-dlp alone writes into a read: which version of it made it. */
private const val YT_DLP_MARK = "_version"

/** [json], a reader's read of a link - [isComplete] where it holds all yt-dlp's own would: see [Extraction.isComplete]. */
internal fun extractionOf(json: String, isComplete: Boolean): Extraction {
    val parsed = JSONObject(json)
    // Handed to yt-dlp as it is, a read's day has to be yt-dlp's own: one kept from before, or any reader's, is made so.
    val read = if (withYtDlpDay(parsed)) parsed.toString() else json
    return Extraction(read, mediaInfoOf(parsed), isComplete, expiryOf(parsed), isYtDlps = parsed.has(YT_DLP_MARK))
}

/**
 * Makes [json]'s `upload_date` - and each entry's - the YYYYMMDD yt-dlp reads it as, or drops it where it holds no day: yt-dlp
 * fails the whole download on any other, a "20261023Z" as much as a "2026-10-23". True where anything was changed.
 */
internal fun withYtDlpDay(json: JSONObject): Boolean {
    var changed = false
    val day = json.opt("upload_date")
    if (day != null && day != JSONObject.NULL && !(day is String && YtDlpDay.matches(day))) {
        val digits = (day as? String)?.filter(Char::isDigit)?.take(8)?.takeIf { it.length == 8 }
        if (digits != null) json.put("upload_date", digits) else json.remove("upload_date")
        changed = true
    }
    json.optJSONArray("entries")?.let { entries -> for (i in 0 until entries.length()) entries.optJSONObject(i)?.let { if (withYtDlpDay(it)) changed = true } }
    return changed
}

private val YtDlpDay = Regex("""\d{8}""")

/** How long before its streams' own expiry a read is let go: a download started then has time to finish. */
private const val EXPIRY_MARGIN_MS = 30 * 60 * 1000L

/** What a read is marked as, in yt-dlp's `_type`, where its link serves a file that is not media - see [MediaInfo.isFile]. */
internal const val FILE_TYPE = "file"

/** [json], yt-dlp's info JSON, read into what the app shows and downloads from. */
internal fun mediaInfoOf(json: JSONObject): MediaInfo {
    val entries = json.optJSONArray("entries")?.takeIf { json.optString("_type") == "playlist" }
    val formats = json.optJSONArray("formats")?.objects().orEmpty()
    // The one recorded, where its site marks it - else the one it plays by default.
    val originalPreference = formats.maxOfOrNull { it.optInt("language_preference", 0) }?.coerceIn(DEFAULT_LANGUAGE_PREFERENCE, ORIGINAL_LANGUAGE_PREFERENCE)
        ?: ORIGINAL_LANGUAGE_PREFERENCE
    return MediaInfo(
        id = json.stringOrNull("id"),
        title = json.stringOrNull("title") ?: json.stringOrNull("webpage_url").orEmpty(),
        uploader = json.stringOrNull("uploader") ?: json.stringOrNull("channel"),
        durationSeconds = json.optDouble("duration").takeUnless(Double::isNaN)?.toLong(),
        thumbnailUrl = json.stringOrNull("thumbnail")
            ?: json.optJSONArray("thumbnails")?.lastUrl()
            ?: entries?.optJSONObject(0)?.optJSONArray("thumbnails")?.lastUrl(),
        site = json.stringOrNull("extractor_key"),
        formats = formats.mapNotNull { formatOf(it, originalPreference) },
        // Each once: a channel's main page lists its tabs, every one by the channel's own id.
        entries = entries?.objects()?.mapNotNull(::entryOf)?.distinctBy { it.id },
        track = json.stringOrNull("track"),
        artist = json.stringOrNull("artist") ?: json.stringOrNull("creator"),
        year = json.stringOrNull("release_year") ?: json.stringOrNull("upload_date")?.take(4),
        chaptersJson = json.optJSONArray("chapters")?.takeIf { it.length() > 0 }?.toString(),
        statsJson = videoStatsJsonOf(json),
        language = json.stringOrNull("language"),
        webpageUrl = json.stringOrNull("webpage_url"),
        uploaderUrl = json.stringOrNull("channel_url") ?: json.stringOrNull("uploader_url")
            ?: json.stringOrNull("channel").takeIf { json.stringOrNull("extractor_key") == "Instagram" }.let(PublisherPictures::pageOfInstagram),
        uploaderPicture = json.stringOrNull("uploader_picture"),
        madeCaptions = json.optJSONObject("subtitles")?.keys()?.asSequence()?.toList().orEmpty(),
        automaticCaptions = json.optJSONObject("automatic_captions")?.keys()?.asSequence()?.toList().orEmpty(),
        isFile = json.optString("_type") == FILE_TYPE,
    )
}

/** yt-dlp's marks on a YouTube sound, by its `language_preference`: the one recorded, the one played by default, one dubbed, one that describes what is seen. */
internal const val ORIGINAL_LANGUAGE_PREFERENCE = 10
private const val DEFAULT_LANGUAGE_PREFERENCE = 5
internal const val DUBBED_LANGUAGE_PREFERENCE = -1
internal const val DESCRIPTIVE_LANGUAGE_PREFERENCE = -10

/**
 * The sound [format] holds, by yt-dlp's `language` and `language_preference` - the one recorded at no less than
 * [originalPreference]. Null where it names no language.
 */
private fun audioTrackOf(format: JSONObject, originalPreference: Int): AudioTrack? {
    val language = format.stringOrNull("language")?.takeIf { format.stringOrNull("acodec") != "none" } ?: return null
    val preference = format.optInt("language_preference", 0)
    val kind = when {
        preference >= originalPreference -> AudioTrackKind.ORIGINAL
        preference <= DESCRIPTIVE_LANGUAGE_PREFERENCE || language.endsWith(DESCRIPTIVE_SUFFIX) -> AudioTrackKind.DESCRIPTIVE
        preference != 0 -> AudioTrackKind.DUBBED
        else -> AudioTrackKind.OTHER
    }
    return AudioTrack(language, kind)
}

/** The earliest moment one of [json]'s stream addresses stops working, less a margin - null where none says. */
internal fun expiryOf(json: JSONObject): Long? {
    val urls = json.optJSONArray("formats")?.objects()?.mapNotNull { it.stringOrNull("url") }.orEmpty()
    return urls.mapNotNull { url ->
        Regex("""[?&](?:expire|x-expires)=(\d+)""").find(url)?.groupValues?.get(1)?.toLongOrNull()?.times(1000)
    }.minOrNull()?.minus(EXPIRY_MARGIN_MS)
}

private fun formatOf(format: JSONObject, originalPreference: Int): MediaFormat? {
    val id = format.stringOrNull("format_id") ?: return null
    // Storyboards are pictures of the video to seek over, not a way to download it.
    if (format.optString("format_note") == "storyboard" || format.optString("ext") == "mhtml") return null
    val videoCodec = format.stringOrNull("vcodec")?.takeUnless { it == "none" }
    val audioCodec = format.stringOrNull("acodec")?.takeUnless { it == "none" }
    val height = format.optInt("height").takeIf { it > 0 && videoCodec != null }
    val exactSize = format.optLong("filesize").takeIf { it > 0 }
    val approximateSize = format.optLong("filesize_approx").takeIf { it > 0 }
    val protocol = format.optString("protocol")
    val headers = format.optJSONObject("http_headers")?.let { headers -> headers.keys().asSequence().associateWith { headers.optString(it) } }.orEmpty()
    return MediaFormat(
        id = id,
        extension = format.optString("ext"),
        height = height,
        fps = format.optInt("fps").takeIf { it > 0 },
        videoCodec = videoCodec,
        audioCodec = audioCodec,
        bitrateKbps = (format.optDouble("tbr").takeUnless(Double::isNaN) ?: format.optDouble("abr").takeUnless(Double::isNaN))?.toInt(),
        sizeBytes = exactSize ?: approximateSize,
        isSizeApproximate = exactSize == null,
        directUrl = format.stringOrNull("url")?.takeIf { protocol == "https" || protocol == "http" },
        headers = headers,
        audioTrack = audioTrackOf(format, originalPreference),
        isSoundAlone = format.optString("vcodec") == "none" && format.optString("acodec") != "none",
    )
}

private fun entryOf(entry: JSONObject): PlaylistEntry? {
    val id = entry.stringOrNull("id") ?: return null
    return PlaylistEntry(
        id = id,
        url = entry.stringOrNull("url") ?: entry.stringOrNull("webpage_url") ?: return null,
        title = entry.stringOrNull("title") ?: id,
        uploader = entry.stringOrNull("uploader") ?: entry.stringOrNull("channel"),
        durationSeconds = entry.optDouble("duration").takeUnless(Double::isNaN)?.toLong(),
        thumbnailUrl = entry.stringOrNull("thumbnail") ?: entry.optJSONArray("thumbnails")?.lastUrl(),
    )
}

internal fun JSONObject.stringOrNull(name: String): String? = optString(name).takeIf { has(name) && !isNull(name) && it.isNotBlank() }

internal fun JSONArray.objects(): List<JSONObject> = List(length()) { optJSONObject(it) }.filterNotNull()

private fun JSONArray.lastUrl(): String? = objects().lastOrNull()?.stringOrNull("url")
