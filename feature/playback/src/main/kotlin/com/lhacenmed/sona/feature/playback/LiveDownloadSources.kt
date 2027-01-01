package com.lhacenmed.sona.feature.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.CmcdConfiguration
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.exoplayer.util.ReleasableExecutor
import androidx.media3.extractor.text.SubtitleParser
import com.google.common.base.Supplier
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.downloader.DownloadEvent
import com.lhacenmed.sona.core.downloader.LiveDownloads
import com.lhacenmed.sona.core.model.Track
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min

/** How long a read at the end of a part still growing waits for more of it, before it looks again. */
private const val GROWTH_WAIT_MS = 100L

/**
 * A download played as it downloads - see [LiveDownloads] - by either player: each of its parts read as it grows, a video's
 * sound and picture played together, and played on as what it saved once it is over (see [followLiveDownloads]).
 */
@OptIn(UnstableApi::class)
@Singleton
class LiveDownloadSources @Inject constructor(private val live: LiveDownloads) {

    /** [upstream], reading a download's part by its address as it grows - every other address as [upstream] reads it. */
    internal fun dataSourceFactory(upstream: DataSource.Factory): DataSource.Factory = DataSource.Factory {
        val other = upstream.createDataSource()
        val growing = GrowingPartDataSource()
        object : DataSource by other {
            private var opened: DataSource? = null

            override fun addTransferListener(transferListener: TransferListener) {
                other.addTransferListener(transferListener)
                growing.addTransferListener(transferListener)
            }

            override fun open(dataSpec: DataSpec): Long {
                val source = if (dataSpec.uri.scheme == LiveDownloads.SCHEME) growing else other
                opened = source
                return source.open(dataSpec)
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = checkNotNull(opened).read(buffer, offset, length)

            override fun getUri(): Uri? = opened?.uri

            override fun getResponseHeaders(): Map<String, List<String>> = opened?.responseHeaders.orEmpty()

            override fun close() {
                opened?.close()
                opened = null
            }
        }
    }

    /**
     * [delegate], making a download's address the sources of its parts - its sound and picture played as one - and every other
     * item as [delegate] makes it, each read through [dataSourceFactory].
     */
    internal fun mediaSourceFactory(delegate: MediaSource.Factory, dataSourceFactory: DataSource.Factory): MediaSource.Factory = object : MediaSource.Factory by delegate {
        private val progressive = ProgressiveMediaSource.Factory(dataSourceFactory)

        override fun setDrmSessionManagerProvider(drmSessionManagerProvider: DrmSessionManagerProvider): MediaSource.Factory = apply {
            delegate.setDrmSessionManagerProvider(drmSessionManagerProvider)
            progressive.setDrmSessionManagerProvider(drmSessionManagerProvider)
        }

        override fun setLoadErrorHandlingPolicy(loadErrorHandlingPolicy: LoadErrorHandlingPolicy): MediaSource.Factory = apply {
            delegate.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
            progressive.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
        }

        // Java's default methods are not delegated by `by`: each is passed on here, or it would be lost.
        override fun setCmcdConfigurationFactory(cmcdConfigurationFactory: CmcdConfiguration.Factory): MediaSource.Factory = apply {
            delegate.setCmcdConfigurationFactory(cmcdConfigurationFactory)
            progressive.setCmcdConfigurationFactory(cmcdConfigurationFactory)
        }

        // Deprecated, but a caller still setting it must reach both factories as with any other.
        @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
        override fun experimentalParseSubtitlesDuringExtraction(parseSubtitlesDuringExtraction: Boolean): MediaSource.Factory = apply {
            delegate.experimentalParseSubtitlesDuringExtraction(parseSubtitlesDuringExtraction)
            progressive.experimentalParseSubtitlesDuringExtraction(parseSubtitlesDuringExtraction)
        }

        override fun setSubtitleParserFactory(subtitleParserFactory: SubtitleParser.Factory): MediaSource.Factory = apply {
            delegate.setSubtitleParserFactory(subtitleParserFactory)
            progressive.setSubtitleParserFactory(subtitleParserFactory)
        }

        override fun experimentalSetCodecsToParseWithinGopSampleDependencies(codecsToParseWithinGopSampleDependencies: Int): MediaSource.Factory = apply {
            delegate.experimentalSetCodecsToParseWithinGopSampleDependencies(codecsToParseWithinGopSampleDependencies)
            progressive.experimentalSetCodecsToParseWithinGopSampleDependencies(codecsToParseWithinGopSampleDependencies)
        }

        override fun setDownloadExecutor(downloadExecutor: Supplier<ReleasableExecutor>): MediaSource.Factory = apply {
            delegate.setDownloadExecutor(downloadExecutor)
            progressive.setDownloadExecutor(downloadExecutor)
        }

        override fun createMediaSource(mediaItem: MediaItem): MediaSource {
            val address = mediaItem.localConfiguration?.uri?.toString().orEmpty()
            val id = LiveDownloads.parse(address)?.takeIf { it.second == null }?.first ?: return delegate.createMediaSource(mediaItem)
            val partCount = live.downloads.value[id]?.parts?.size?.coerceAtLeast(1) ?: 1
            // Each carries the item itself, so the player knows it as it was asked for.
            val sources = (0 until partCount).map { index ->
                progressive.createMediaSource(mediaItem.buildUpon().setUri(LiveDownloads.addressOf(id, index)).build())
            }
            return sources.singleOrNull() ?: MergingMediaSource(*sources.toTypedArray())
        }
    }

    /**
     * One part of a download, read as it is fetched: where it holds no more yet, it waits for it until the part is whole - see
     * [LiveDownloads] - so playing catches up with the download rather than ending where it has got to. Where a part is fetched
     * all over at once, only what it holds is read - see [DownloadEvent.Part.held] - and what is waited for is fetched next.
     */
    private inner class GrowingPartDataSource : BaseDataSource(/* isNetwork = */ false) {
        private var file: RandomAccessFile? = null
        private var uri: Uri? = null
        private var id = 0L
        private var part: DownloadEvent.Part? = null
        private var position = 0L
        private var bytesRemaining = C.LENGTH_UNSET.toLong()

        override fun open(dataSpec: DataSpec): Long {
            val (id, index) = LiveDownloads.parse(dataSpec.uri.toString()) ?: throw IOException("Not a download: ${dataSpec.uri}")
            val part = live.downloads.value[id]?.parts?.getOrNull(index ?: 0) ?: throw FileNotFoundException("Not downloading: ${dataSpec.uri}")
            this.id = id
            this.part = part
            uri = dataSpec.uri
            transferInitializing(dataSpec)
            // What it is fetched into until it is whole, then the whole of it - waited for while neither is there yet.
            var source = part.growing.takeIf { it.exists() } ?: part.whole.takeIf { it.exists() }
            while (source == null) {
                if (live.downloads.value[id]?.isOver != false) throw FileNotFoundException("Never downloaded: ${part.whole}")
                waitForGrowth()
                source = part.growing.takeIf { it.exists() } ?: part.whole.takeIf { it.exists() }
            }
            position = dataSpec.position
            bytesRemaining = dataSpec.length
            file = RandomAccessFile(source, "r").apply {
                seek(position)
                // Fetched all over at once, it is its whole size from the first: how much there is to read is known.
                if (part.held != null && bytesRemaining == C.LENGTH_UNSET.toLong()) bytesRemaining = (length() - position).coerceAtLeast(0)
            }
            transferStarted(dataSpec)
            return bytesRemaining
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0 || bytesRemaining == 0L) return if (length == 0) 0 else C.RESULT_END_OF_INPUT
            val file = checkNotNull(file)
            val wanted = if (bytesRemaining == C.LENGTH_UNSET.toLong()) length else min(length.toLong(), bytesRemaining).toInt()
            while (true) {
                val opened = checkNotNull(part)
                val download = live.downloads.value[id]
                // Whether it was whole is asked before reading: an end read after it was whole is the end.
                val isWhole = download?.isWhole(opened) ?: true
                // As it is fetched now: resumed since it was opened, it says anew what it holds.
                val held = (download?.parts?.firstOrNull { it.whole == opened.whole } ?: opened).held
                val ready = held?.invoke(position, wanted.toLong())?.toInt() ?: wanted
                val read = if (ready > 0) file.read(buffer, offset, ready) else C.RESULT_END_OF_INPUT
                if (read > 0) {
                    position += read
                    if (bytesRemaining != C.LENGTH_UNSET.toLong()) bytesRemaining -= read
                    bytesTransferred(read)
                    return read
                }
                if (isWhole) return C.RESULT_END_OF_INPUT
                waitForGrowth()
            }
        }

        override fun getUri(): Uri? = uri

        override fun close() {
            uri = null
            file?.close()
            file = null
            transferEnded()
        }
    }
}

/** Waits for a part to grow - ended by the player cancelling the load, as it interrupts its loading thread. */
private fun waitForGrowth() {
    try {
        Thread.sleep(GROWTH_WAIT_MS)
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        throw InterruptedIOException("Stopped waiting for the download").apply { initCause(e) }
    }
}

/** The download this item plays as it downloads - null for any other, the track it became once saved among them. */
internal val MediaItem.liveDownloadId: Long? get() = LiveDownloads.parse(mediaId)?.first

/**
 * Has this player play on each download it plays as it downloads, once that is over, as what it saved: the [library]'s own track,
 * with all the library has of it - its graph, its chapters, its captions, where it was left - or, one the library does not hold,
 * the file alone. One playing goes on from the same moment; [onSaved] is told what is about to become what.
 */
internal suspend fun Player.followLiveDownloads(live: LiveDownloads, library: LibraryRepository, onSaved: (from: MediaItem, saved: MediaItem, track: Track?) -> Unit = { _, _, _ -> }) {
    live.downloads.collect { downloads ->
        for (item in List(mediaItemCount, ::getMediaItemAt)) {
            val (id, _) = LiveDownloads.parse(item.localConfiguration?.uri?.toString().orEmpty()) ?: continue
            val file = downloads[id]?.saved ?: continue
            val track = library.trackAt(file.path)
            // Looked for again: the queue may have changed while the library was asked.
            val index = (0 until mediaItemCount).firstOrNull { getMediaItemAt(it).mediaId == item.mediaId } ?: continue
            val saved = track?.toMediaItem() ?: item.buildUpon().setUri(Uri.fromFile(file)).build()
            onSaved(item, saved, track)
            playOnAs(index, saved)
        }
    }
}

/**
 * Puts [item] in the place of the one at [index], going on from the same moment where that one is playing: moved straight to it,
 * so the player prepares it once and there - never from its start first, nor by way of whatever else follows in the queue.
 */
internal fun Player.playOnAs(index: Int, item: MediaItem) {
    if (index != currentMediaItemIndex) return replaceMediaItem(index, item)
    val positionMs = currentPosition
    addMediaItem(index, item)
    seekTo(index, positionMs)
    removeMediaItem(index + 1)
}
