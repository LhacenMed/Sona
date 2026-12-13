package com.lhacenmed.sona.core.downloader

import com.lhacenmed.sona.core.downloader.DirectTransfer.PartRecord
import com.lhacenmed.sona.core.downloader.transfer.contentRangeOf
import com.lhacenmed.sona.core.downloader.transfer.transferClient
import com.lhacenmed.sona.core.downloader.transfer.validatorOf
import com.lhacenmed.sona.core.model.DownloaderPreferences
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** How many bytes are compared at each end of what a stopped download holds. */
private const val SAMPLE_BYTES = 64L * 1024

/** What the media a download fetches is known by in its folder - see [HeldBytes.mark]. */
private const val MEDIA_FILE_NAME = "media"

/**
 * What a stopped download had fetched, carried on by another download of the same media - its link changed, as a site's signed
 * links expire, or given again - so a large file paused one day is finished the next from the new link, never fetched twice.
 *
 * Carried over only where every stream it holds is proven, byte for byte, to be the very file the new link serves: the bytes
 * at both ends of what it holds are asked of the new link and compared, and the size of the whole must agree - so a file
 * changed on its site, or another of the same name, is never joined onto them.
 */
@Singleton
class HeldBytes @Inject constructor(private val workspaces: DownloadWorkspaces) {
    private val client = OkHttpClient()

    /** Keeps in [id]'s folder what media of [info] it fetches - what another download of it is found by. */
    fun mark(id: Long, info: MediaInfo) {
        mediaKeyOf(info)?.let { File(workspaces.of(id), MEDIA_FILE_NAME).writeText(it) }
    }

    /**
     * Whether the stopped download [stoppedId] of [stoppedUrl] fetched the same media as [info] at [url] - by the key it was
     * marked with, or, for one marked before keys were kept or of no id, by its link naming the same file.
     */
    fun isSameMedia(stoppedId: Long, stoppedUrl: String, info: MediaInfo, url: String): Boolean {
        val marked = workspaces.existing(stoppedId)?.let { File(it, MEDIA_FILE_NAME) }?.takeIf(File::isFile)?.readText()
        return (marked != null && marked == mediaKeyOf(info)) || namesSameFile(stoppedUrl, url)
    }

    /**
     * Carries on in [id]'s folder what the stopped download [stoppedId] fetched of [info] - each stream it holds proven, by
     * asking the new link with [requestHeaders] as [preferences] say, to be the file that link serves - once [claim] takes
     * the stopped download over, as no other download can since. Each is moved where it is further than [id]'s own copy of
     * it, with the captions it made where [id] has none, and the rest of its folder deleted. How many bytes were carried over
     * - null where any of its streams is not the same file, or it holds none: it is then another's, and left as it is. Throws
     * where the new link cannot be reached.
     */
    suspend fun carryOver(
        stoppedId: Long,
        id: Long,
        info: MediaInfo,
        requestHeaders: Map<String, String>,
        preferences: DownloaderPreferences,
        claim: suspend () -> Boolean,
    ): Long? {
        val from = workspaces.existing(stoppedId) ?: return null
        val proven = withContext(Dispatchers.IO) {
            val client = preferences.transferClient(client)
            heldStreamsIn(from).ifEmpty { return@withContext null }.map { held ->
                val format = held.formatIn(info) ?: return@withContext null
                val url = format.directUrl ?: return@withContext null
                val total = held.totalBytes ?: format.sizeBytes?.takeIf { !format.isSizeApproximate }
                val served = client.sameBytes(url, format.headers + requestHeaders, held.file, held.ranges, total) ?: return@withContext null
                held to served
            }
        } ?: return null
        if (!claim()) return null
        return withContext(Dispatchers.IO) {
            val into = workspaces.of(id)
            val own = heldStreamsIn(into).associateBy { it.name }
            var carried = 0L
            proven.filter { (held) -> held.heldBytes > (own[held.name]?.heldBytes ?: 0) }.forEach { (held, served) ->
                own[held.name]?.files?.forEach(File::delete)
                held.files.forEach { file -> if (!file.renameTo(File(into, file.name))) throw IOException("Could not move ${file.name}") }
                // A direct download's record now asks the new link with what tells its file from a changed one there.
                held.record?.let { File(into, DIRECT_RECORD_NAME).writeText(it.copy(validator = served.validator).toJson()) }
                carried += held.heldBytes
            }
            File(from, CAPTIONS_FOLDER_NAME).takeIf { it.isDirectory && !File(into, CAPTIONS_FOLDER_NAME).exists() }?.renameTo(File(into, CAPTIONS_FOLDER_NAME))
            workspaces.discard(listOf(stoppedId))
            carried
        }
    }
}

/** What a link answered as it was found to serve the bytes held: what tells its file from a changed one, as `If-Range` asks it. */
internal class Served(val validator: String?)

/**
 * One stream a download's folder holds: a file fetched directly - with its record of which parts it holds - or one yt-dlp
 * fetches, whole or growing in its `.part`. Its [ranges] are the bytes it holds, of [totalBytes] where that is known.
 */
internal class HeldStream(
    /** What it is called whole - the same in any download of the same media. */
    val name: String,
    val file: File,
    val ranges: List<LongRange>,
    val totalBytes: Long?,
    val record: PartRecord? = null,
) {
    val heldBytes: Long get() = ranges.sumOf { it.last - it.first + 1 }

    /** Every file of it in its folder. */
    val files: List<File> get() = listOfNotNull(file, File(file.parentFile, DIRECT_RECORD_NAME).takeIf { record != null })

    /**
     * The format of [info] it is of: the one its record names; the one its name names - yt-dlp's `.f137.` - else the only one
     * fetched in one piece, or the only one of its extension. Null where that cannot be told.
     */
    fun formatIn(info: MediaInfo): MediaFormat? {
        val direct = info.formats.filter { it.directUrl != null }
        record?.let { return direct.firstOrNull { it.id == record.formatId } }
        Regex("""\.f([^.]+)\.[^.]+$""").find(name)?.let { match -> return direct.firstOrNull { it.id == match.groupValues[1] } }
        return direct.singleOrNull() ?: direct.singleOrNull { it.extension == name.substringAfterLast('.') }
    }
}

/** The streams [folder] holds, and the bytes each holds - none of a fragmented stream, whose pieces are not one file. */
internal fun heldStreamsIn(folder: File): List<HeldStream> {
    File(folder, DIRECT_PART_NAME).takeIf(File::isFile)?.let { part ->
        val record = File(folder, DIRECT_RECORD_NAME).takeIf(File::isFile)?.readText()?.let(PartRecord::parse) ?: return emptyList()
        // Where each part has got to - every byte of it in the file, or the record claims more than the disk kept.
        val ranges = record.parts.filter { it.current > it.from }.map { it.from until it.current }
            .takeIf { it.isNotEmpty() && part.length() >= it.maxOf { range -> range.last + 1 } } ?: return emptyList()
        return listOf(HeldStream(DIRECT_PART_NAME, part, ranges, record.totalBytes, record))
    }
    return folder.listFiles().orEmpty()
        .filter { it.isFile && File(it.path.removeSuffix(".part")).isStream && it.length() > 0 }
        .map { file ->
            val isWhole = !file.name.endsWith(".part")
            HeldStream(file.name.removeSuffix(".part"), file, listOf(0 until file.length()), totalBytes = if (isWhole) file.length() else null)
        }
        // A stream whole and growing both: the whole is what it holds.
        .groupBy { it.name }.map { (_, copies) -> copies.maxBy { it.heldBytes } }
}

/**
 * Whether [url] serves the very bytes [file] holds at [ranges] - those at the start of the first and the end of the last, each
 * asked for alone - of a file of [totalBytes] where that is known, the same size in every answer. Null where it is not the
 * same file, or is not served in ranges. Throws where the link cannot be reached, or its server fails.
 */
internal fun OkHttpClient.sameBytes(url: String, headers: Map<String, String>, file: File, ranges: List<LongRange>, totalBytes: Long?): Served? {
    val first = ranges.firstOrNull() ?: return null
    val last = ranges.last()
    val samples = listOf(first.first..minOf(first.last, first.first + SAMPLE_BYTES - 1), maxOf(last.first, last.last - SAMPLE_BYTES + 1)..last.last).distinct()
    var total = totalBytes
    var validator: String? = null
    RandomAccessFile(file, "r").use { held ->
        for (sample in samples) {
            val request = Request.Builder().url(url)
                .apply { headers.forEach { (name, value) -> header(name, value) } }
                .header("Range", "bytes=${sample.first}-${sample.last}")
                .build()
            val served = newCall(request).execute().use { response ->
                if (response.code in 500..599) throw IOException("HTTP Error ${response.code}")
                val range = contentRangeOf(response.header("Content-Range"))
                if (response.code != 206 || range?.start != sample.first || range.total == null || (total != null && range.total != total)) return null
                total = range.total
                validator = validatorOf(response)
                checkNotNull(response.body).source().use { source ->
                    val wanted = sample.last - sample.first + 1
                    if (!source.request(wanted)) return null
                    source.readByteArray(wanted)
                }
            }
            val own = ByteArray(served.size).also { held.seek(sample.first); held.readFully(it) }
            if (!own.contentEquals(served)) return null
        }
    }
    return Served(validator)
}

/** What the media of [info] is known by: its site and its id there - null where it has none. */
internal fun mediaKeyOf(info: MediaInfo): String? = info.id?.takeIf { !info.isPlaylist }?.let { "${info.site}:$it" }

/** Whether [a] and [b] link to the same file by name: the same path, ending in a file's name with its extension - its host and query aside. */
internal fun namesSameFile(a: String, b: String): Boolean {
    val first = a.toHttpUrlOrNull() ?: return false
    val second = b.toHttpUrlOrNull() ?: return false
    return first.encodedPath == second.encodedPath && first.pathSegments.last().substringAfterLast('.', "").length in 2..5
}
