package com.lhacenmed.sona.core.designsystem.component.cover

import android.content.ContentResolver
import android.graphics.Bitmap
import android.os.Build
import android.util.Size
import coil3.ImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import coil3.request.bitmapConfig
import coil3.request.maxBitmapSize
import coil3.size.Dimension
import coil3.size.pxOrElse
import coil3.toAndroidUri
import com.lhacenmed.sona.core.common.cover.isMediaFile
import com.lhacenmed.sona.core.common.cover.isVideo
import com.lhacenmed.sona.core.common.cover.mediaThumbnailOf
import java.io.File
import kotlin.math.min
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** The side a thumbnail is asked for at when Coil gives it no size. */
private const val FALLBACK_SIZE_PX = 512

/**
 * How many are made at once: each opens its file, and a video's takes the device's decoder. More would only make every one of them
 * slower - and while they wait, one scrolled out of sight is never begun.
 */
private val Makers = Semaphore((Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4))

/**
 * A track's or a video's cover, wherever one is drawn - [mediaThumbnailOf] - kept once made, so a list shows every cover
 * at once, where reading each file's picture or decoding a frame of each would lay them out one by one, and again on
 * every launch.
 *
 * A track MediaStore indexes has Android's own thumbnail, which Android keeps. Every other cover is made here, and so is
 * kept here instead, in Coil's disk cache: a video's, which Android's would show by a frame it picked once and never
 * again; a file Android does not index - one addressed by its path, as the Private Folder's are; and any before Android
 * 10. Made once, it is read back from then on at whatever size it is drawn, rather than taken from the file again: see [MadePictures].
 * It is kept by the file's last change, so a file changed in place is thumbnailed afresh.
 */
class MediaThumbnailFetcher private constructor(
    private val uri: android.net.Uri,
    private val options: Options,
    private val imageLoader: ImageLoader,
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        val size = Size(
            side(options.size.width, options.maxBitmapSize.width),
            side(options.size.height, options.maxBitmapSize.height),
        )
        val isFile = uri.scheme == ContentResolver.SCHEME_FILE
        val isVideo = uri.isVideo
        if (!isFile && !isVideo && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return resultOf(thumbnail(size), size, isVideo = false)

        // A file by its last change; an address MediaStore gave carries its own - see withCoverVersion.
        val key = if (isFile) "cover:${uri.path}:${File(checkNotNull(uri.path)).lastModified()}" else "cover:$uri"
        val picture = MadePictures.get(imageLoader.diskCache, key, size, options.bitmapConfig) { side ->
            Makers.withPermit { mediaThumbnailOf(options.context, uri, Size(side, side)) }
        }
        return resultOf(checkNotNull(picture) { "$uri has no thumbnail" }, size, isVideo)
    }

    /** A side [asked] for, no longer than [most]. */
    private fun side(asked: Dimension, most: Dimension): Int =
        min(asked.pxOrElse { FALLBACK_SIZE_PX }, most.pxOrElse { Int.MAX_VALUE }).coerceAtLeast(1)

    /** A video's picture too small to fill [size] is all there is of it, so nothing larger is asked for again - but for a point lost in rounding. */
    private fun resultOf(bitmap: Bitmap, size: Size, isVideo: Boolean): FetchResult = ImageFetchResult(
        image = bitmap.asImage(),
        isSampled = !isVideo || (bitmap.width > size.width - 2 && bitmap.height > size.height - 2),
        dataSource = DataSource.DISK,
    )

    private fun thumbnail(size: Size): Bitmap =
        checkNotNull(mediaThumbnailOf(options.context, uri, size)) { "$uri has no thumbnail" }

    /** Takes every track's and video's own address, and leaves any other to the fetchers after it. */
    object Factory : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? =
            data.toAndroidUri().takeIf { it.isMediaFile }?.let { MediaThumbnailFetcher(it, options, imageLoader) }
    }
}
