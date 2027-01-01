package com.lhacenmed.sona.feature.download

import com.lhacenmed.sona.core.data.LibraryContent
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.data.itemsOrEmpty
import com.lhacenmed.sona.core.database.dao.DownloadDao
import com.lhacenmed.sona.core.database.entity.DownloadEntity
import com.lhacenmed.sona.core.database.entity.toDomain
import com.lhacenmed.sona.core.downloader.EmbeddedExtras
import com.lhacenmed.sona.core.model.ClipRange
import com.lhacenmed.sona.core.model.Download
import com.lhacenmed.sona.core.model.DownloadChoices
import com.lhacenmed.sona.core.model.DownloadKind
import com.lhacenmed.sona.core.model.DownloadOptions
import com.lhacenmed.sona.core.model.Track
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** How far apart in length two files may be and still be the same recording - those nearest the likeliest. */
private const val NEAR_LENGTH_SECONDS = 10
private const val SAME_LENGTH_SECONDS = 2

/** How sure a file is a copy, from 0 to 100, for it to be asked about - and for it to be told as one. See [likeness]. */
internal const val LIKELY_CONFIDENCE = 60
internal const val CERTAIN_CONFIDENCE = 90

/** The most files of about the length whose tags are read for the video's link - the rest of the library is never opened. */
private const val TAG_READS = 24

/** A YouTube video's id, in any of its links. */
private val VideoIdInLink = Regex("""(?:[?&]v=|youtu\.be/|/shorts/|/live/|/embed/)([\w-]{11})""")

/**
 * What a video's title adds to its song's - "(Official Video)", "[Lyrics]" - and the words that say only how it was published,
 * or who joins in; and whatever is not a letter or a digit.
 */
private val TitleNoise = Regex("""\s*[(\[][^)\]]*[)\]]""")
private val NoiseWords = setOf("official", "video", "audio", "lyrics", "lyric", "hd", "hq", "4k", "mv", "visualizer", "topic", "ft", "feat", "featuring")
private val NotAWord = Regex("""[^\p{L}\p{N}]+""")

/**
 * What a download saves, beyond its kind, that tells two downloads of one link apart: its picture's quality or its sound's
 * format, the part of it, and whether its captions are in it. Two of one link that differ in any are two downloads.
 */
data class DownloadForm(val quality: String?, val clip: ClipRange?, val hasCaptions: Boolean)

/** What a download with [choices] and [options] saves - see [DownloadForm]. */
fun formOf(choices: DownloadChoices, options: DownloadOptions) = DownloadForm(
    quality = when (choices.kind) {
        DownloadKind.VIDEO -> choices.videoQuality.name
        DownloadKind.AUDIO -> choices.audioFormat.name
        DownloadKind.SUBTITLES, DownloadKind.FILE -> null
    },
    clip = options.clip,
    hasCaptions = choices.kind == DownloadKind.VIDEO && (options.subtitleLanguages?.isNotEmpty() ?: choices.captions),
)

/**
 * What a download would save, as it is looked for: its link, its video's id, its kind, its [title], its length - and, for a
 * sound, the song it is.
 */
data class CopyQuery(
    val url: String,
    val videoId: String?,
    val kind: DownloadKind,
    val title: String?,
    val songTitle: String?,
    val songArtist: String?,
    val durationSeconds: Long?,
)

/**
 * The library looked through for what is to be downloaded, as it goes: what it has found so far, for each kind it may be
 * downloaded as, by link - each of a playlist's videos by its own, the surest first - and whether it [isDone].
 */
data class LibraryCheck(val copies: Map<DownloadKind, Map<String, List<LibraryCopy>>> = emptyMap(), val isDone: Boolean = false) {
    /** What it has found of each link, downloaded as [kind] in [form] - those of another form left out: see [LibraryCopy.isOf]. */
    fun of(kind: DownloadKind, form: DownloadForm): Map<String, List<LibraryCopy>> =
        copies[kind].orEmpty().mapValues { (_, found) -> found.filter { it.isOf(form) } }.filterValues { it.isNotEmpty() }

    /** This, with [found] - copies of [url], downloaded as [kind] - added to it. */
    fun with(kind: DownloadKind, url: String, found: List<LibraryCopy>): LibraryCheck {
        val byLink = copies[kind].orEmpty()
        val merged = (byLink[url].orEmpty() + found).distinctBy(LibraryCopy::path).sortedByDescending(LibraryCopy::confidence)
        return copy(copies = copies + (kind to (byLink + (url to merged))))
    }
}

/**
 * A copy of what a download would save, already in the library: [title] at [path], [confidence] sure - from 0 to 100 - that it
 * is the very one. Saved by Sona, it is known in its [form]; any other file's is not.
 */
data class LibraryCopy(val title: String, val path: String, val confidence: Int, val form: DownloadForm? = null) {
    val isExact: Boolean get() = confidence >= CERTAIN_CONFIDENCE

    /**
     * Whether it is a copy of a download in [form]: one Sona saved, in that very form; any other, of the whole of it - a part of
     * a video is never taken for one found in the library.
     */
    fun isOf(form: DownloadForm): Boolean = this.form?.equals(form) ?: (form.clip == null)
}

/**
 * What the library holds already of what is to be downloaded - "Already in your library" - whichever app saved it, each as sure
 * as what tells it is:
 * - certain: downloaded by Sona before and still saved, by its link - in the form it was saved in; a file of the library of
 *   the same kind naming the video's id, or whose tags carry its link, as yt-dlp, Seal and YTDLnis write it;
 * - as sure as it is alike - see [likeness] - a file about as long whose title, artist and name share the words of the
 *   video's title, or of the song it is.
 *
 * Its length narrows the library to a handful of files before any title is compared or any file opened: everything else is
 * read from what is in memory - the history and the library as they stand - each file's words worked out once for every link
 * looked for, so a playlist of hundreds is looked through as fast as one video.
 */
@Singleton
class LibraryCopies @Inject constructor(
    private val dao: DownloadDao,
    private val library: LibraryRepository,
) {
    /** What the library holds of each of [queries], by its link, the surest first - those it holds nothing of left out. */
    suspend fun of(queries: List<CopyQuery>): Map<String, List<LibraryCopy>> {
        val found = mutableMapOf<String, List<LibraryCopy>>()
        find(queries) { url, copies -> found[url] = (found[url].orEmpty() + copies).distinctBy(LibraryCopy::path).sortedByDescending(LibraryCopy::confidence) }
        return found
    }

    /**
     * Looks for what the library holds of each of [queries], saying what it finds to [onFound] - by its query's link - the moment
     * it is found: first all that is read from memory, for every query at once; then the tags of the few files as long as each,
     * the one thing that opens files. Returns once it has looked everywhere.
     */
    suspend fun find(queries: List<CopyQuery>, onFound: (url: String, copies: List<LibraryCopy>) -> Unit) {
        val history = dao.saved().map(DownloadEntity::toDomain)
        // The library as it is once read - never the empty list it is while it is read, which would hold nothing of anything.
        val tracks = library.tracks.first { it is LibraryContent.Ready }.itemsOrEmpty
        val videos = library.videos.first { it is LibraryContent.Ready }.itemsOrEmpty
        withContext(Dispatchers.IO) {
            val files = (tracks + videos).map(::LibraryFile)
            val searches = queries.map { query -> Search(query, history, files) }
            searches.forEach { search -> search.copies.takeIf { it.isNotEmpty() }?.let { onFound(search.query.url, it) } }
            searches.forEach { search -> search.taggedCopies().takeIf { it.isNotEmpty() }?.let { onFound(search.query.url, it) } }
        }
    }
}

/**
 * One query looked for: [copies] - what is found from memory alone, as it is made - then [taggedCopies], the files about as long
 * as it that are not found yet whose tags carry its video's link.
 */
private class Search(val query: CopyQuery, history: List<Download>, files: List<LibraryFile>) {
    private val videoId = query.videoId
    private val nearLength: List<LibraryFile>
    private val found: Set<LibraryFile>
    val copies: List<LibraryCopy>

    init {
        val ofLink = history.filter { saved -> saved.url == query.url || (videoId != null && videoIdOf(saved.url) == videoId) }
        val downloaded = ofLink.filter { it.choices.kind == query.kind }.flatMap { saved ->
            val form = formOf(saved.choices, saved.options)
            saved.savedPaths.filter { File(it).exists() }.map { LibraryCopy(saved.title ?: File(it).nameWithoutExtension, it, 100, form) }
        }
        // What Sona saved of this link is known with the form it was saved in - never taken again for a file of no known form.
        val ownPaths = ofLink.flatMapTo(HashSet()) { it.savedPaths }
        val sameKind = files.filter { it.track.isVideo == (query.kind == DownloadKind.VIDEO) && it.track.path !in ownPaths }
        val named = if (videoId == null) emptyList() else sameKind.filter { videoId in it.fileName }
        nearLength = query.durationSeconds?.let { seconds -> sameKind.filter { abs(it.track.durationMs / 1000 - seconds) <= NEAR_LENGTH_SECONDS } }.orEmpty()
        val alike = (nearLength - named.toSet()).mapNotNull { file -> confidenceOf(file).takeIf { it >= LIKELY_CONFIDENCE }?.let { file to it } }
        found = (named + alike.map { it.first }).toSet()
        copies = (downloaded + named.map { LibraryCopy(it.track.title, it.track.path, 100) } +
            alike.map { (file, confidence) -> LibraryCopy(file.track.title, file.track.path, confidence) }).distinctBy(LibraryCopy::path)
    }

    /** How sure [file] is the query's - by the video's own title, or by the song it is: the surer of the two. */
    private fun confidenceOf(file: LibraryFile): Int {
        val seconds = query.durationSeconds ?: return 0
        return listOfNotNull(
            query.title?.let { likeness(it, null, seconds, file) },
            query.songTitle?.let { likeness(it, query.songArtist, seconds, file) },
        ).maxOrNull() ?: 0
    }

    fun taggedCopies(): List<LibraryCopy> = if (videoId == null) {
        emptyList()
    } else {
        (nearLength - found).take(TAG_READS).filter { EmbeddedExtras.mentions(File(it.track.path), videoId) }.map { LibraryCopy(it.track.title, it.track.path, 100) }
    }
}

private fun likeness(title: String, artist: String?, seconds: Long, file: LibraryFile): Int =
    likeness(title, artist, seconds, file.track.title, file.track.artist, file.nameWithoutExtension, file.track.durationMs / 1000)

/**
 * How sure, from 0 to 100, a file titled [fileTitle] by [fileArtist], named [fileName], [fileSeconds] long, is what is titled
 * [title] - by [artist], where known - and is [seconds] long: by how many of their words they share - the file's title with its
 * artist, or its name, whichever shares more - and how near their lengths are. Sharing too few words, or more than
 * [NEAR_LENGTH_SECONDS] apart, it is none: a length alone says nothing, nor a title alone.
 */
internal fun likeness(title: String, artist: String?, seconds: Long, fileTitle: String, fileArtist: String, fileName: String, fileSeconds: Long): Int {
    val wanted = wordsOf(title)
    val withArtist = wanted + artist?.let(::wordsOf).orEmpty()
    val fileWords = listOf(wordsOf(fileTitle) + wordsOf(fileArtist), wordsOf(fileName))
    val shared = fileWords.maxOf { words -> maxOf(diceOf(wanted, words), diceOf(withArtist, words)) }
    val apart = abs(seconds - fileSeconds)
    if (shared < MIN_SHARED_WORDS || apart > NEAR_LENGTH_SECONDS) return 0
    val near = if (apart <= SAME_LENGTH_SECONDS) 1.0 else (1.0 - (apart - SAME_LENGTH_SECONDS).toDouble() / (NEAR_LENGTH_SECONDS - SAME_LENGTH_SECONDS)).coerceAtLeast(0.0)
    return (100 * (0.75 * shared + 0.25 * near)).roundToInt()
}

/** The least part of their words two titles share to be alike at all. */
private const val MIN_SHARED_WORDS = 0.5

/** How much of their words [a] and [b] share - Dice's: twice those shared over all of both, from 0 to 1. */
private fun diceOf(a: Set<String>, b: Set<String>): Double = if (a.isEmpty() || b.isEmpty()) 0.0 else 2.0 * (a intersect b).size / (a.size + b.size)

/** The words a title is compared by: without what a video adds to it, in lower case, each once. */
private fun wordsOf(text: String): Set<String> =
    text.replace(TitleNoise, " ").lowercase().split(NotAWord).filterTo(HashSet()) { it.isNotEmpty() && it !in NoiseWords }

/** A file of the library, with what it is compared by worked out once: its file's name, with and without its extension. */
private class LibraryFile(val track: Track) {
    val fileName: String = File(track.path).name
    val nameWithoutExtension: String = File(track.path).nameWithoutExtension
}

/** [url]'s YouTube video id - null for any other link. */
internal fun videoIdOf(url: String): String? = VideoIdInLink.find(url)?.groupValues?.get(1)

/** Whether two links are of one video for certain: the same link, or of the same YouTube video however each is written. */
internal fun isSameVideo(link: String, other: String): Boolean = link == other || videoIdOf(link)?.let { it == videoIdOf(other) } == true
