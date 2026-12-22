package com.lhacenmed.sona.core.downloader

import com.lhacenmed.sona.core.model.DownloadChoices
import com.lhacenmed.sona.core.model.DownloadKind
import com.lhacenmed.sona.core.model.DownloadOptions
import com.lhacenmed.sona.core.model.DownloaderPreferences
import com.lhacenmed.sona.core.model.VideoFormat

/** How yt-dlp is asked to say what it does - one line each, Sona's own, apart from everything else it writes. */
internal object YtDlpLines {
    const val ITEM = "SONA_ITEM"
    const val PROGRESS = "SONA_PROGRESS"
    const val SAVED = "SONA_SAVED"

    /** What a download's files come to, as yt-dlp expects: its sound's and its picture's, where they are fetched apart, then the whole's. */
    const val SIZE = "SONA_SIZE"
}

/**
 * What a download adds to its sound and picture - each of which can fail on its own as yt-dlp and the sites change, and is then
 * left out, so the media is saved without it rather than not at all: see [YtDlp.download]. Told apart by the [steps] yt-dlp
 * names it by in its log, or the [words] it fails with.
 */
internal enum class DownloadExtra(private val steps: List<String>, private val words: List<String> = emptyList()) {
    CAPTIONS(listOf("[EmbedSubtitle]", "[SubtitlesConvertor]"), listOf("video subtitles")),
    COVER(listOf("[EmbedThumbnail]", "[ThumbnailsConvertor]"), listOf("thumbnail")),
    /** Its tags and chapters, which yt-dlp embeds in one step. */
    TAGS(listOf("[Metadata]", "[MetadataParser]")),
    SPONSOR_CUTS(listOf("[SponsorBlock]", "[ModifyChapters]")),
    CHAPTER_FILES(listOf("[SplitChapters]")),
    ;

    companion object {
        /** What yt-dlp says where the media itself failed: it names no step as it starts fetching, so the last one named is no part of it. */
        private val MediaWords = listOf("unable to download video data", "content too short", "No space left")

        /** The extra a run failed at, by the [lastStep] it named before failing or its [errors] - null where the media itself failed. */
        fun failedIn(lastStep: String?, errors: String): DownloadExtra? =
            entries.firstOrNull { lastStep in it.steps && MediaWords.none { word -> errors.contains(word, ignoreCase = true) } } ?: entries.firstOrNull { extra -> extra.words.any { errors.contains(it, ignoreCase = true) } }
    }
}

/** A music cover cut to a square from the middle of a video's wide frame. */
private const val SQUARE_COVER = "ThumbnailsConvertor+ffmpeg_o:-c:v mjpeg -vf crop=\"'if(gt(ih,iw),iw,ih)':'if(gt(iw,ih),ih,iw)'\""

/**
 * What yt-dlp is told to download with these choices, [options] and [preferences] - the one place each becomes yt-dlp's, so a
 * choice added is a line added here. [captionLanguages] is which of a video's captions are embedded - see
 * [captionLanguagesOf] - null for none. [decodesAv1InHardware] is whether the device decodes AV1 in hardware at the quality
 * chosen, which a video's format asks. [hasSoundsApart] is whether the video's sounds are fetched apart from its picture - see
 * [MediaInfo.hasSoundsApart]. [leftOut] are the extras it goes without.
 */
internal fun DownloadChoices.toArguments(
    options: DownloadOptions,
    preferences: DownloaderPreferences,
    captionLanguages: String?,
    decodesAv1InHardware: Boolean,
    leftOut: Set<DownloadExtra> = emptySet(),
    hasSoundsApart: Boolean = true,
): List<String> = buildList {
    // The name the user gave it is its title too - in its tags, and in what it says as it goes: first, so all that is read of
    // its title after reads it. A file's name holds no `\`, which a replacement would read as its own.
    options.fileName?.let { addAll(listOf("--replace-in-metadata", "title,track", "(?s).+", it)) }
    when (kind) {
        DownloadKind.VIDEO -> {
            val formatId = options.formatId
            if (options.audioLanguages.isNotEmpty()) add("--audio-multistreams")
            // [whole] with the further sounds picked, each a track after its first - with fewer where the video lacks the last of them.
            fun withMoreSounds(whole: String) = options.audioLanguages.indices.reversed().joinToString("") { last ->
                whole + options.audioLanguages.take(last + 1).joinToString("") { "+ba${inLanguage(it)}" } + "/"
            }
            if (formatId != null) {
                // A picture with no sound of its own is given the best there is - "ba+137/137" - first in the language picked.
                val picked = audioLanguage?.takeIf { formatId.startsWith("ba+") }
                    ?.let { "ba${inLanguage(it)}${formatId.removePrefix("ba").substringBefore('/')}/" }.orEmpty() + formatId
                addAll(listOf("-f", withMoreSounds("($picked)") + picked))
            } else {
                // The sound first: small, it is soon whole, so the picture plays with it as it downloads - see LiveDownloads - and any
                // further ones after both, so what plays is never two sounds and no picture. With a
                // picture alone: one that may carry its own sound - a file whose codecs its site does not say, as Facebook's - is
                // merged away into the sound alone. Without one, yt-dlp's own order: the best picture with the best sound, else
                // the best whole file.
                val language = audioLanguage?.let(::inLanguage).orEmpty()
                val sound = "ba$language"
                val inOwnLanguage = when {
                    language.isEmpty() -> ""
                    hasSoundsApart -> "$sound+bv/"
                    else -> "b$language/"
                }
                addAll(listOf("-f", withMoreSounds("$sound+bv") + inOwnLanguage + "ba+bv/bv*+ba/b", "-S", videoSorter(decodesAv1InHardware)))
            }
            addAll(listOf("--merge-output-format", "mp4"))
            captionLanguages?.takeIf { DownloadExtra.CAPTIONS !in leftOut }?.let { languages ->
                addAll(preferences.captionArguments(languages))
                // In the video itself, as tracks of its own, which every player reads - and then only there, unless they are kept
                // too: yt-dlp keeps the files it embedded beside the video where it is told to write them, unless told otherwise.
                if (!subtitlesAsFile) {
                    add("--embed-subs")
                    if (!preferences.keepsSubtitleFiles) addAll(listOf("--compat-options", "no-keep-subs"))
                }
            }
        }

        DownloadKind.AUDIO -> {
            addAll(listOf("-f", options.formatId ?: (audioLanguage?.let { "${if (hasSoundsApart) "ba" else "b"}${inLanguage(it)}/" }.orEmpty() + "ba/b"), "-x", "--audio-quality", "0"))
            audioFormat.extension?.let { addAll(listOf("--audio-format", it)) }
            // A song's cover is cut square, as covers are; a video keeps its picture as wide as it is.
            if (DownloadExtra.COVER !in leftOut) addAll(listOf("--ppa", SQUARE_COVER))
            // A song's own title and artist where the site knows them - YouTube Music's - the video's and its channel's otherwise.
            if (DownloadExtra.TAGS !in leftOut) {
                addAll(listOf("--parse-metadata", "%(track,title)s:%(meta_title)s", "--parse-metadata", "%(artist,uploader)s:%(meta_artist)s"))
            }
        }

        // The video read, never fetched: its captions written alone - and nothing else here is for them.
        DownloadKind.SUBTITLES -> {
            add("--skip-download")
            captionLanguages?.let { addAll(preferences.captionArguments(it)) }
            return@buildList
        }

        DownloadKind.FILE -> error("A file is downloaded as it is served - see DirectTransfer.formatFor")
    }
    // The cover inside the file, so the file shows it wherever it goes - in the library, Android's own, a song's and a video's
    // alike: Android reads a file's own picture before ever taking a frame of a video.
    if (DownloadExtra.COVER !in leftOut) {
        addAll(listOf("--embed-thumbnail", "--convert-thumbnails", "jpg"))
        // Kept beside it too, as a file of its own - yt-dlp deletes what it embedded unless told to write it.
        if (preferences.savesThumbnail) add("--write-thumbnail")
    }
    if (DownloadExtra.TAGS !in leftOut) {
        addAll(listOf("--embed-metadata", "--embed-chapters", "--parse-metadata", "%(release_year,upload_date)s:%(meta_date)s"))
    }
    if (skipSponsors && preferences.sponsorSegments.isNotEmpty() && DownloadExtra.SPONSOR_CUTS !in leftOut) {
        addAll(listOf("--sponsorblock-remove", preferences.sponsorSegments.joinToString(",") { it.id }))
    }
    options.clip?.let { addAll(listOf("--download-sections", "*${it.startSeconds}-${it.endSeconds}", "--force-keyframes-at-cuts")) }
    if (options.splitChapters && DownloadExtra.CHAPTER_FILES !in leftOut) add("--split-chapters")
}

/**
 * What yt-dlp is told to write of a video's captions: those [languages] picks, made by people - or by its site, where it
 * [DownloaderPreferences.writesAutoSubtitles] - in the [DownloaderPreferences.subtitleFormat] chosen.
 */
private fun DownloaderPreferences.captionArguments(languages: String) = buildList {
    add("--write-subs")
    if (writesAutoSubtitles) add("--write-auto-subs")
    addAll(listOf("--sub-langs", languages))
    subtitleFormat.extension?.let { addAll(listOf("--convert-subs", it)) }
}

/** yt-dlp's filter for what is in [language] - quoted where a site names it in more than a code. */
private fun inLanguage(language: String): String =
    if (PlainLanguage.matches(language)) "[language=$language]" else "[language=\"${language.replace("\\", "\\\\").replace("\"", "\\\"")}\"]"

private val PlainLanguage = Regex("""[\w.-]+""")

/**
 * How yt-dlp ranks a video's formats - Seal's sorter: the codec its [VideoFormat] prefers, then no taller than the quality
 * chosen. Quality prefers AV1 only where the device decodes it in hardware, and VP9 otherwise. Before any of it, the sound
 * recorded: a dubbed one in a container liked better never stands in for it.
 */
private fun DownloadChoices.videoSorter(decodesAv1InHardware: Boolean): String {
    val format = when (videoFormat) {
        VideoFormat.LEGACY -> "proto,vcodec:h264,ext"
        VideoFormat.QUALITY -> if (decodesAv1InHardware) "vcodec:av01" else "vcodec:vp9.2"
    }
    return listOfNotNull("lang", format, videoQuality.height?.let { "res:$it" }).joinToString(",")
}

/**
 * What every request yt-dlp makes is told: through the proxy, at the rate, over IPv4 and, where it [archives], remembering what
 * it downloaded. Signed in it is told apart, for each link - see [YtDlp.withCookies].
 */
internal fun DownloaderPreferences.networkArguments(runtime: DownloaderRuntime, archives: Boolean = true): List<String> = buildList {
    activeProxy?.let { addAll(listOf("--proxy", it)) }
    activeRateLimit?.let { addAll(listOf("--limit-rate", it)) }
    if (forcesIpv4) add("--force-ipv4")
    if (usesArchive && archives) addAll(listOf("--download-archive", runtime.archiveFile.path))
}

/**
 * What yt-dlp is told about every download, whatever was chosen: to save to [outputDir] by way of [tempDir], named by
 * [fileNameTemplate] - a chapter's file within a folder of its video's, where it [splitsChapters] - a stream in fragments fetched
 * [concurrentFragments] at a time, and to say each item, its
 * progress - with yt-dlp's own words for it - and each file saved - with its Most replayed graph and its chapters - on lines
 * of Sona's own, beside all else it says.
 */
/** [headers] - what the browser a link was found in sent for it - as yt-dlp sends headers of its own, the last of one name winning. */
internal fun headerArguments(headers: Map<String, String>): List<String> =
    headers.flatMap { (name, value) -> listOf("--add-header", "$name:$value") }

internal fun downloadArguments(
    outputDir: String,
    tempDir: String,
    fileNameTemplate: String,
    splitsChapters: Boolean,
    concurrentFragments: Int,
): List<String> = buildList {
    addAll(listOf("-P", "home:$outputDir", "-P", "temp:$tempDir", "-o", fileNameTemplate))
    if (splitsChapters) addAll(listOf("-o", "chapter:%(title).100B/%(section_number)02d - %(section_title).100B.%(ext)s"))
    addAll(
        listOf(
            // A link to one video in a playlist is the video: a playlist's own link is still the playlist.
            "--no-playlist",
            "--concurrent-fragments", concurrentFragments.toString(),
            // Few, as each asks the same server: past them the run is tried again, from another where there is one - see [retryingConnection].
            "--retries", "3",
            "--no-mtime",
            // Everything it does written out, as Seal and YTDLnis show it - --print alone would quiet it.
            "--no-quiet",
            "--progress",
            // Once a second at most: what the notification can show, and the log keeps.
            "--progress-delta", "1",
            "--progress-template",
            "download:${YtDlpLines.PROGRESS} %(progress.downloaded_bytes)s %(progress.total_bytes,progress.total_bytes_estimate)s %(progress.speed)s " +
                "%(progress._default_template)s",
            "--print", "before_dl:${YtDlpLines.ITEM} %(playlist_index|)s %(n_entries|)s %(title)s",
            "--print",
            "before_dl:${YtDlpLines.SIZE} %(requested_formats.0.filesize,requested_formats.0.filesize_approx|)s " +
                "%(requested_formats.1.filesize,requested_formats.1.filesize_approx|)s %(filesize,filesize_approx|)s",
            "--print", "after_move:${YtDlpLines.SAVED} %(.{filepath,heatmap,chapters,$VIDEO_STATS_FIELDS})j",
        ),
    )
}
