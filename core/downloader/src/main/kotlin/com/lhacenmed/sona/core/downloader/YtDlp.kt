package com.lhacenmed.sona.core.downloader

import android.content.Context
import android.os.SystemClock
import android.webkit.WebSettings
import com.lhacenmed.sona.core.common.coroutines.runSuspendCatching
import com.lhacenmed.sona.core.common.network.NetworkMonitor
import com.lhacenmed.sona.core.model.DownloadChoices
import com.lhacenmed.sona.core.model.DownloadKind
import com.lhacenmed.sona.core.model.DownloadOptions
import com.lhacenmed.sona.core.model.DownloaderPreferences
import com.lhacenmed.sona.core.model.FILE_NAME_EXTENSION
import com.lhacenmed.sona.core.model.YtDlpChannel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONTokener

/** What a download says as it goes. */
sealed interface DownloadEvent {
    /** Another of its videos begins - [index] of [count] for a playlist's. */
    data class Item(val title: String, val index: Int?, val count: Int?) : DownloadEvent

    /** How far the file downloading is - each null while unknown. */
    data class Progress(
        val downloadedBytes: Long?,
        val totalBytes: Long?,
        val bytesPerSecond: Long?,
        /** How far the one file fetching now is, where the rest is the download's whole - see [WholeProgress]. */
        val fileFraction: Float? = null,
    ) : DownloadEvent {
        val fraction: Float? get() = fractionOf(downloadedBytes, totalBytes)
    }

    /**
     * A file it begins to download into - one of a video's streams, or the whole - growing at [growing] until it is whole at
     * [whole], which it may be from the first: what is played as it downloads - see [LiveDownloads]. One that grows from its
     * start holds as much as its length says; one fetched in parts, its whole size from the first, says by [held] how many bytes
     * it has from a place on, no further than wanted - see `FileParts.heldFrom`.
     */
    data class Part(val growing: File, val whole: File, val held: ((position: Long, wanted: Long) -> Long)? = null) : DownloadEvent

    /** A line of what the download does, in the downloader's own words - its log's, and its notification's. */
    data class Log(val line: String) : DownloadEvent

    /**
     * A file saved where it belongs, with the Most replayed graph, the chapters and the counts - see [videoStatsJsonOf] - its
     * site gave it, as yt-dlp gives them - see [EmbeddedExtras].
     */
    data class Saved(val file: File, val heatmapJson: String?, val chaptersJson: String?, val statsJson: String? = null) : DownloadEvent
}

/** How far [downloadedBytes] of [totalBytes] is, from 0 to 1 - null while either is unknown. */
fun fractionOf(downloadedBytes: Long?, totalBytes: Long?): Float? =
    if (downloadedBytes != null && totalBytes != null && totalBytes > 0) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else null

/** The downloader is not on this device: it has to be downloaded first - see [DownloaderRuntime]. */
class DownloaderMissingException : Exception("The downloader is not downloaded")

/** yt-dlp wrote nothing, and fetched nothing, for [STALL_MILLIS]: ended, as stuck. */
class DownloadStalledException : Exception("Nothing downloaded for ${STALL_MILLIS / 60_000} minutes")

/** How long a run may go writing nothing and fetching nothing before it is taken as stuck - and how often that is looked at. */
private const val STALL_MILLIS = 120_000L
private const val STALL_CHECK_MILLIS = 10_000L

/** All [folder] holds, in bytes. */
private fun sizeOf(folder: File): Long = folder.walkTopDown().filter(File::isFile).sumOf(File::length)

/** yt-dlp is running - downloading, reading a link - so it is not updated: an update replaces the file it reads itself from. */
class DownloaderBusyException : Exception("yt-dlp is running")

/** yt-dlp failed - with its own words why. */
class YtDlpException(message: String) : Exception(message)

/** Nothing saved: yt-dlp's download archive has it as downloaded before - see [DownloaderPreferences.usesArchive]. */
class DownloadedBeforeException : Exception("Downloaded before: it is recorded in the download archive")

/** How yt-dlp ends the line saying it let a video go, as the archive has it. */
private const val ARCHIVED_LINE = "has already been recorded in the archive"

/** What a download reads: the link itself, or [infoJson] - the link already read, so it is not read again. */
class DownloadSource(val url: String, val infoJson: File?)

/**
 * yt-dlp, run with the programs the app carries and what [DownloaderRuntime] downloaded for them - kept up to date in place.
 *
 * Each call runs one process, ended with the coroutine that called it.
 */
@Singleton
class YtDlp @Inject constructor(
    @ApplicationContext private val context: Context,
    private val runtime: DownloaderRuntime,
    private val transcriptionUsage: TranscriptionUsage,
    private val browserCookies: BrowserCookies,
    private val networkMonitor: NetworkMonitor,
) {
    /** What lets a run start, or an update - see [update] - one at a time: never one while the other is under way. */
    private val gate = Mutex()
    private val runs = AtomicInteger()
    private val isUpdating = MutableStateFlow(false)

    /** Counts a run in - once no update is under way. */
    private suspend fun admit() {
        while (true) {
            isUpdating.first { !it }
            gate.withLock {
                if (!isUpdating.value) {
                    runs.incrementAndGet()
                    return
                }
            }
        }
    }

    /**
     * Runs [block] signed in to [url]'s site as the app's browser is, where downloads read sites signed in: with the cookies
     * the browser holds for it the moment it starts, sent as that browser - see [BrowserCookies.fileFor] - their file gone once
     * it is over. Nothing where the browser holds none for it.
     */
    private suspend fun <T> withCookies(url: String, preferences: DownloaderPreferences, block: suspend (List<String>) -> T): T {
        val file = if (preferences.usesCookies) browserCookies.fileFor(url, File(context.cacheDir, "cookies")) else null
        try {
            val arguments = file?.let { cookies ->
                listOf("--cookies", cookies.path) + if (preferences.sendsUserAgent) {
                    listOf("--add-header", "User-Agent:${preferences.userAgent.ifBlank { WebSettings.getDefaultUserAgent(context) }}")
                } else {
                    emptyList()
                }
            }.orEmpty()
            return block(arguments)
        } finally {
            file?.delete()
        }
    }

    /**
     * [url], read into yt-dlp's info JSON - one video with its formats and every caption it has, or a playlist with its
     * videos - given [extraArguments] beside its own. YouTube's translated captions are listed only where yt-dlp is told it
     * may write them.
     *
     * Never told of the download archive: a read only looks, and yt-dlp skips a video the archive holds - printing `null` for
     * it - so a video downloaded once could never be read again, to download it again or read its details. Whether it was
     * downloaded before is the download's to tell - see [DownloadedBeforeException]. Skipped all the same - by a saved
     * command's filter - it throws, saying why, as yt-dlp says.
     */
    internal suspend fun infoJson(url: String, preferences: DownloaderPreferences, extraArguments: List<String>): JSONObject {
        var errors = ""
        val output = withCookies(url, preferences) { cookies ->
            val arguments = buildList {
                addAll(listOf("-J", "--flat-playlist", "--no-playlist", "--write-auto-subs"))
                addAll(preferences.networkArguments(runtime, archives = false))
                addAll(cookies)
                addAll(extraArguments)
                add(url)
            }
            run(arguments, onErrors = { errors = it })
        }
        return runCatching { JSONTokener(output).nextValue() as? JSONObject }.getOrNull()
            ?: throw YtDlpException(skipReasonOf("$output\n$errors") ?: "yt-dlp read nothing of $url")
    }

    /**
     * Downloads [source] with [choices], [options] and [preferences] into [outputDir] by way of its download's [workspace] - see
     * [DownloadWorkspaces] - saying what it does to [onEvent] as it goes. yt-dlp carries on there what it fetched before, from
     * its last byte.
     */
    suspend fun download(
        source: DownloadSource,
        choices: DownloadChoices,
        options: DownloadOptions,
        preferences: DownloaderPreferences,
        workspace: File,
        outputDir: File,
        onEvent: (DownloadEvent) -> Unit,
    ) {
        val target = source.infoJson?.let { listOf("--load-info-json", it.path) } ?: listOf(source.url)
        val read = source.infoJson?.let { JSONObject(it.readText()) }
        // The sounds picked, as this very read names them: it may not be the one they were picked from, and another names them
        // its own way, or lacks one - left out then, rather than the rest with it.
        val info = read?.let(::mediaInfoOf)?.takeUnless { it.isPlaylist }
        val sounds = if (info == null) choices else choices.copy(audioLanguage = info.audioLanguageFor(choices.audioLanguage))
        val moreLanguages = info?.furtherAudioLanguagesFor(options.audioLanguages, sounds.audioLanguage) ?: options.audioLanguages
        (options.audioLanguages.size - moreLanguages.size).takeIf { it > 0 }?.let { onEvent(DownloadEvent.Log("[sona] $it of the audio tracks picked are not in the video")) }
        val subtitlesAlone = choices.kind == DownloadKind.SUBTITLES
        val wantsCaptions = subtitlesAlone || (choices.kind == DownloadKind.VIDEO && choices.captions)
        // The captions Sona makes - transcribed from the speech, translated - are made first, and listed in the read yt-dlp is
        // handed as files of their own.
        val made = File(workspace, CAPTIONS_FOLDER_NAME)
        val picked = options.subtitleLanguages?.takeIf { wantsCaptions }?.let { codes ->
            val transcribed = CaptionTranscription.make(read, codes, made, preferences, transcriptionUsage) { onEvent(DownloadEvent.Log("[sona] $it")) }
            CaptionTranslation.make(read, transcribed, made)
        }
        val hasTranslations = read != null && picked != null && picked != options.subtitleLanguages
        if (hasTranslations) source.infoJson.writeText(read.toString())
        val captionLanguages = when {
            !wantsCaptions -> null
            picked != null -> exactCaptionLanguages(picked)
            else -> captionLanguagesOf(read, preferences)
        }
        // Captions alone are saved where Sona then finds them - yt-dlp says nothing of the files it only moves - and moves them
        // where they belong.
        val savesTo = if (subtitlesAlone) File(workspace, "subtitles").apply { deleteRecursively() } else outputDir
        // What yt-dlp says of captions, for why none were saved.
        val captionNotes = mutableListOf<String>()
        // Whether yt-dlp let a video go as downloaded before, by the archive - and whether it saved anything at all.
        var isInArchive = false
        var hasSaved = false
        var fetchedBytes = 0L
        suspend fun runOnce(languages: String?, target: List<String>, leftOut: Set<DownloadExtra>, onStep: (String) -> Unit) = withCookies(source.url, preferences) { cookies ->
            val arguments = buildList {
                addAll(
                    sounds.toArguments(
                        options.copy(audioLanguages = moreLanguages), preferences, languages, decodesAv1InHardware(choices.videoQuality.height), leftOut,
                        hasSoundsApart = info?.hasSoundsApart != false || info.audioTracks.isEmpty(),
                    ),
                )
                // The archive is of what was saved as sound or picture: captions alone are neither held back by it nor kept in it -
                // and one asked for again anyway is downloaded, as it is recorded there already.
                addAll(preferences.networkArguments(runtime, archives = choices.kind.isMedia && !options.downloadsAgain))
                addAll(cookies)
                // A name the user gave is taken as it is - its `%` not read as a template's.
                val fileName = options.fileName?.let { it.replace("%", "%%") + FILE_NAME_EXTENSION } ?: preferences.fileNameTemplate
                addAll(downloadArguments(savesTo.path, workspace.path, fileName, options.splitChapters, preferences.concurrentFragments))
                if (hasTranslations) add("--enable-file-urls")
                addAll(headerArguments(options.requestHeaders))
                options.commandArguments?.let(::splitArguments)?.let(::addAll)
                addAll(target)
            }
            // Its errors among the rest, in the order it wrote them: its log is all it said.
            val progress = WholeProgress(countsStreamsOnly = !subtitlesAlone)
            run(arguments, mergesErrors = true, watched = workspace, onLine = { line ->
                onStep(line)
                progress.read(line)
                parseLine(line)?.let(progress::of)?.let { event ->
                    if (event is DownloadEvent.Saved) hasSaved = true
                    if (event is DownloadEvent.Progress) fetchedBytes = maxOf(fetchedBytes, event.downloadedBytes ?: 0)
                    onEvent(event)
                }
                logLineOf(line)?.let { onEvent(DownloadEvent.Log(it)) }
                if (line.endsWith(ARCHIVED_LINE)) isInArchive = true
                if (subtitlesAlone && line.contains("subtitle", ignoreCase = true) && (line.startsWith("WARNING") || line.startsWith("ERROR"))) captionNotes += line
            })
        }
        // Each extra yt-dlp fails at is left out and the run tried again - from what it fetched, so only what is left runs: the media
        // saved without it rather than not at all.
        val leftOut = mutableSetOf<DownloadExtra>()
        suspend fun runLeavingOut(languages: String?, target: List<String>) {
            while (true) {
                // The step yt-dlp last named, which its failure is of.
                var lastStep: String? = null
                try {
                    runOnce(languages, target, leftOut) { line -> if (line.startsWith('[')) lastStep = line.substringBefore(']') + "]" }
                    return
                } catch (e: Exception) {
                    if (e !is YtDlpException && e !is DownloadStalledException) throw e
                    // Captions alone have nothing to save without them.
                    val extra = if (subtitlesAlone) null else DownloadExtra.failedIn(lastStep, e.message.orEmpty())
                    if (extra == null || !leftOut.add(extra)) throw e
                    onEvent(DownloadEvent.Log("[sona] Saving without its ${extra.name.lowercase().replace('_', ' ')}: yt-dlp failed at them"))
                }
            }
        }
        suspend fun runWith(languages: String?, target: List<String>) = retryingConnection(
            isOnline = { networkMonitor.isOnline.value },
            fetchedBytes = { fetchedBytes },
            onRetry = { onEvent(DownloadEvent.Log("[sona] $it")) },
        ) {
            // Looked at before each try: a server may stop answering, or a network be changed for one it does not answer on.
            if (read != null && moveToAnswering(read, preferences) { onEvent(DownloadEvent.Log("[sona] $it")) }) source.infoJson.writeText(read.toString())
            runLeavingOut(languages, target)
        }
        if (!subtitlesAlone || captionLanguages != null) runWith(captionLanguages, target)
        if (!subtitlesAlone) {
            // Nothing saved as it was downloaded before: said so, rather than over with nothing to show.
            if (isInArchive && !hasSaved) throw DownloadedBeforeException()
            return
        }
        // None from the app's own read: yt-dlp reads the link itself - its own ways of asking the site for captions - and is asked
        // for the same languages, else those of the speech.
        if (source.infoJson != null && written(savesTo).isEmpty()) {
            onEvent(DownloadEvent.Log("[sona] No subtitles from the read: yt-dlp reads the link itself"))
            runWith(captionLanguages ?: captionLanguagesOf(null, preferences), listOf(source.url))
        }
        val listed = read?.let { it.keysOf("subtitles") + it.keysOf("automatic_captions") }.orEmpty()
        val why = listOf(
            NO_SUBTITLES,
            "Asked for: ${captionLanguages ?: "none"}",
            "The read lists: ${listed.take(20).joinToString(", ").ifEmpty { "none" }}${if (listed.size > 20) ", …" else ""}",
        ) + captionNotes
        withContext(Dispatchers.IO) { saveSubtitles(savesTo, outputDir, why.joinToString("\n"), onEvent) }
    }

    /** The files yt-dlp wrote into [folder] - those in folders the file name template names too. */
    private fun written(folder: File): List<File> = folder.walkTopDown().filter(File::isFile).toList()

    /** Moves every caption file written into [folder] to [outputDir], each said saved - failing with [why] where there is none. */
    private fun saveSubtitles(folder: File, outputDir: File, why: String, onEvent: (DownloadEvent) -> Unit) {
        val files = written(folder).ifEmpty { throw YtDlpException(why) }
        outputDir.mkdirs()
        files.forEach { file ->
            // Copied, not renamed: the workspace and the folder chosen may be on different storage.
            val saved = file.copyTo(File(outputDir, file.name), overwrite = true)
            file.delete()
            onEvent(DownloadEvent.Saved(saved, heatmapJson = null, chaptersJson = null))
        }
    }

    /** Runs yt-dlp with [arguments] as typed, in [workingDir], every line it writes handed to [onLine] - the terminal's. */
    suspend fun runTyped(arguments: List<String>, workingDir: File, onLine: (String) -> Unit) {
        workingDir.mkdirs()
        run(arguments, onLine, mergesErrors = true, workingDir = workingDir)
    }

    /** The version of yt-dlp in use - null while the downloader is not here. */
    suspend fun version(): String? = runSuspendCatching { run(listOf("--version")).trim() }.getOrNull()

    /**
     * Brings yt-dlp up to date on [channel], saying what it is now. Never while it runs: Python reads yt-dlp's parts from its file
     * as it needs them, and the update puts another file in its place - so it fails with [DownloaderBusyException], and runs
     * asked for as it updates wait the moment it takes.
     */
    suspend fun update(channel: YtDlpChannel): String {
        gate.withLock {
            if (runs.get() > 0) throw DownloaderBusyException()
            isUpdating.value = true
        }
        try {
            run(listOf("--update-to", channel.id), isUpdate = true)
            return runSuspendCatching { run(listOf("--version"), isUpdate = true).trim() }.getOrDefault("")
        } finally {
            isUpdating.value = false
        }
    }

    /**
     * Runs yt-dlp with [arguments], handing each line it writes to [onLine], and gives back all it wrote - ended, with its
     * process, as the calling coroutine is. Fails with yt-dlp's own words should it fail. [mergesErrors] hands its errors
     * to [onLine] too, in the order it wrote them; [workingDir] is where what it is not told where to save is saved.
     */
    private suspend fun run(
        arguments: List<String>,
        onLine: (String) -> Unit = {},
        mergesErrors: Boolean = false,
        workingDir: File? = null,
        onErrors: (String) -> Unit = {},
        watched: File? = null,
        isUpdate: Boolean = false,
    ): String {
        if (!isUpdate) admit()
        try {
            return runProcess(arguments, onLine, mergesErrors, workingDir, onErrors, watched)
        } finally {
            if (!isUpdate) runs.decrementAndGet()
        }
    }

    private suspend fun runProcess(
        arguments: List<String>,
        onLine: (String) -> Unit,
        mergesErrors: Boolean,
        workingDir: File?,
        onErrors: (String) -> Unit,
        watched: File?,
    ): String = withContext(Dispatchers.IO) {
        val files = runtime.files() ?: throw DownloaderMissingException()
        val command = buildList {
            add(files.python.path)
            add(files.ytDlp.path)
            addAll(commonArguments(files))
            addAll(arguments)
        }
        val process = ProcessBuilder(command).redirectErrorStream(mergesErrors).directory(workingDir)
            .apply { environment().putAll(environmentOf(context, files)) }
            .start()
        val output = StringBuilder()
        // Ended, its streams are closed too: a program it started, outliving it, could hold them open.
        fun end() {
            process.destroy()
            runCatching { process.inputStream.close() }
            runCatching { process.errorStream.close() }
        }
        val activeAt = AtomicLong(SystemClock.uptimeMillis())
        val hasStalled = AtomicBoolean(false)
        try {
            val errors = coroutineScope {
                // Read beside the output, so neither fills and stalls the process. A stream the process's end closes
                // mid-read is simply over: what it said by then is all it said.
                val errors = async { runCatching { process.errorStream.bufferedReader().readText() }.getOrDefault("") }
                // Cancelled, the process goes: its output ends, and the read below with it.
                val killer = launch { try { awaitCancellation() } finally { end() } }
                // Doing something while it writes, or what it writes into grows - FFmpeg says nothing as it works: stuck otherwise.
                val watchdog = watched?.let { folder ->
                    launch {
                        var size = sizeOf(folder)
                        while (SystemClock.uptimeMillis() - activeAt.get() < STALL_MILLIS) {
                            delay(STALL_CHECK_MILLIS.milliseconds)
                            val grown = sizeOf(folder)
                            if (grown != size) {
                                size = grown
                                activeAt.set(SystemClock.uptimeMillis())
                            }
                        }
                        hasStalled.set(true)
                        end()
                    }
                }
                runCatching {
                    process.inputStream.bufferedReader().forEachLine { line ->
                        activeAt.set(SystemClock.uptimeMillis())
                        output.appendLine(line)
                        onLine(line)
                    }
                }
                killer.cancel()
                watchdog?.cancel()
                errors.await()
            }
            val exitCode = process.waitFor()
            ensureActive()
            if (hasStalled.get()) throw DownloadStalledException()
            onErrors(errors)
            if (exitCode != 0) throw YtDlpException(reasonOf(if (mergesErrors) output.toString() else errors))
            output.toString()
        } finally {
            process.destroy()
        }
    }

    /** What every run is told: to read no configuration but this, to write its lines plainly, and its runtime's tools. */
    private fun commonArguments(files: RuntimeFiles) = listOf(
        "--ignore-config",
        "--newline",
        "--no-colors",
        "--ffmpeg-location", files.ffmpeg.path,
        "--js-runtimes", "quickjs:${files.quickJs.path}",
        // The scripts YouTube's player is read with, fetched once and kept, should this yt-dlp carry none.
        "--remote-components", "ejs:github",
        "--cache-dir", runtime.cacheDir.path,
    )
}

/** Where the programs the downloader brings - yt-dlp, FFmpeg - find what they load and read. */
internal fun environmentOf(context: Context, files: RuntimeFiles) = mapOf(
    "LD_LIBRARY_PATH" to files.libraryDirs.joinToString(":") { it.path },
    "SSL_CERT_FILE" to File(files.pythonHome, "etc/tls/cert.pem").path,
    "OPENSSL_CONF" to files.tlsConfig.path,
    "PYTHONHOME" to files.pythonHome.path,
    "HOME" to files.ytDlp.parent.orEmpty(),
    "TMPDIR" to context.cacheDir.path,
    "PATH" to "${files.python.parent}:${System.getenv("PATH") ?: "/system/bin"}",
)

/**
 * The file [line] says yt-dlp begins - or, resumed, has whole from before it was paused, which plays and counts as much as the
 * rest - null for any other line.
 */
internal fun fileBegunIn(line: String): File? =
    line.substringAfter("[download] Destination: ", "").ifEmpty { line.substringAfter("[download] ", "").substringBefore(" has already been downloaded", "") }
        .takeIf(String::isNotEmpty)?.let { File(it.trim()) }

/** What a line yt-dlp wrote says, where it is one of Sona's own - see [YtDlpLines] - or names a chapter's file. */
internal fun parseLine(line: String): DownloadEvent? {
    line.substringAfter("[SplitChapters] ", "").substringAfter("Destination: ", "").takeIf(String::isNotEmpty)?.let {
        return DownloadEvent.Saved(File(it.trim()), heatmapJson = null, chaptersJson = null)
    }
    fileBegunIn(line)?.let { whole ->
        // Its captions are downloaded the same way, and are no part of what plays.
        return if (whole.isStream) DownloadEvent.Part(File(whole.path + ".part"), whole) else null
    }
    val (tag, rest) = line.split(' ', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
    return when (tag) {
        YtDlpLines.ITEM -> {
            val (index, count, title) = rest.split(' ', limit = 3).let { Triple(it.getOrNull(0), it.getOrNull(1), it.getOrNull(2)) }
            DownloadEvent.Item(title.orEmpty(), index?.toIntOrNull(), count?.toIntOrNull())
        }

        YtDlpLines.PROGRESS -> {
            val values = rest.split(' ').map { it.toDoubleOrNull()?.toLong() }
            DownloadEvent.Progress(values.getOrNull(0), values.getOrNull(1), values.getOrNull(2))
        }

        YtDlpLines.SAVED -> runCatching {
            val json = JSONObject(rest)
            DownloadEvent.Saved(File(json.getString("filepath")), json.optJSONArray("heatmap")?.toString(), json.optJSONArray("chapters")?.toString(), videoStatsJsonOf(json))
        }.getOrNull()

        else -> null
    }
}

/** What [line] reads as in a download's log: yt-dlp's own words, its progress as it writes it untold - null for Sona's own lines. */
internal fun logLineOf(line: String): String? {
    val (tag, rest) = line.split(' ', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
    return when (tag) {
        YtDlpLines.PROGRESS -> rest.split(' ', limit = 4).getOrNull(3)?.trim()?.replace(Spaces, " ")?.takeIf(String::isNotEmpty)?.let { "[download] $it" }
        YtDlpLines.ITEM, YtDlpLines.SAVED, YtDlpLines.SIZE -> null
        else -> line.takeIf(String::isNotBlank)
    }
}

private val Spaces = Regex(" +")

/** Why a download of captions alone saved nothing: the video has none in the languages picked. */
private const val NO_SUBTITLES = "The video has no subtitles in the languages picked"

/** Where the captions Sona makes for a download - transcribed, translated - wait in its folder, carried on with it. */
internal const val CAPTIONS_FOLDER_NAME = "captions"

/** Whether this is a stream of sound or picture - not a caption, a description or a picture - by what it is saved as. */
internal val File.isStream: Boolean get() = extension.lowercase() in MediaExtensions

/**
 * Every container yt-dlp writes sound or picture in - its own `MEDIA_EXTENSIONS`, video and audio, kept whole so no stream it
 * fetches is taken for a caption - and an MPEG-TS a link serves as it is.
 */
private val MediaExtensions = setOf(
    "3g2", "3gp", "f4v", "mk3d", "divx", "mpg", "ogv", "m4v", "wmv", "avi", "flv", "mkv", "mov", "mp4", "webm",
    "aac", "ape", "asf", "f4a", "f4b", "m4b", "m4r", "oga", "ogx", "spx", "vorbis", "wma", "weba", "aiff", "alac", "flac", "m4a", "mka", "mp3", "ogg", "opus", "wav",
    "ts",
)

/** [text] as the arguments a shell would make of it: split at spaces, outside quotes. */
fun splitArguments(text: String): List<String> =
    Regex(""""([^"]*)"|'([^']*)'|(\S+)""").findAll(text).map { match -> match.groupValues.drop(1).firstOrNull(String::isNotEmpty).orEmpty() }.toList()

/** Why yt-dlp let a video go unread, in its own words - "does not pass filter", an age limit - null where it said nothing of it. */
internal fun skipReasonOf(output: String): String? =
    output.lines().map(String::trim).lastOrNull { it.contains("skipping", ignoreCase = true) || it.startsWith("ERROR:") }
        ?.removePrefix("ERROR:")?.removePrefix("[download]")?.trim()?.takeIf(String::isNotEmpty)

/**
 * Why yt-dlp failed, in [output]'s words: each error it named - its reason on the line after where it wrote `ERROR:` alone - or,
 * naming none, its last lines whole.
 */
internal fun reasonOf(output: String): String {
    val lines = output.lines().map(String::trim)
    val named = lines.mapIndexedNotNull { index, line ->
        if (!line.startsWith("ERROR:")) return@mapIndexedNotNull null
        line.removePrefix("ERROR:").trim().ifEmpty { lines.drop(index + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("ERROR:") } }
    }
    return named.distinct().joinToString("\n").ifBlank { lines.filter(String::isNotEmpty).takeLast(REASON_LINES).joinToString("\n") }
}

/** How many of its last lines say why yt-dlp failed, where it named no error. */
private const val REASON_LINES = 5
