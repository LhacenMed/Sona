package com.lhacenmed.sona.core.designsystem.component.cover

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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

/** The side a thumbnail is asked for at when Coil gives it no size. */
private const val FALLBACK_SIZE_PX = 512

/** How finely a thumbnail made here is kept - fine enough that the copy read back looks as the one made did. */
private const val CACHED_THUMBNAIL_QUALITY = 90

/**
 * A track's or a video's cover, wherever one is drawn - [mediaThumbnailOf] - kept once made, so a list shows every cover
 * at once, where reading each file's picture or decoding a frame of each would lay them out one by one, and again on
 * every launch.
 *
 * A track MediaStore indexes has Android's own thumbnail, which Android keeps. Every other cover is made here, and so is
 * kept here instead, in Coil's disk cache: a video's, which Android's would show by a frame it picked once and never
 * again; a file Android does not index - one addressed by its path, as the Private Folder's are; and any before Android
 * 10. Made once, it is read back from then on rather than decoded from the file again each time its row comes into view.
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
        val diskCache = imageLoader.diskCache.takeIf { isFile || isVideo || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q }
            ?: return resultOf(thumbnail(size), size, isVideo)

        // A file by its last change; an address MediaStore gave carries its own - see withCoverVersion. A video's under a
        // key of its own, so none kept blurred, as they were made before, is shown again.
        val kind = if (isVideo) "video-picture" else "thumbnail"
        val sizePx = "${size.width}x${size.height}"
        val cacheKey = if (isFile) "$kind:${uri.path}:${File(checkNotNull(uri.path)).lastModified()}:$sizePx" else "$kind:$uri:$sizePx"
        // Decoded here rather than by Coil, which would take the copy kept for a small cover for the whole picture, and show it
        // enlarged wherever a large one is drawn.
        val kept = diskCache.openSnapshot(cacheKey)?.use { snapshot ->
            BitmapFactory.decodeFile(snapshot.data.toString(), BitmapFactory.Options().apply { inPreferredConfig = options.bitmapConfig })
        }
        if (kept != null) return resultOf(kept, size, isVideo)
        val thumbnail = thumbnail(size)
        diskCache.openEditor(cacheKey)?.let { editor ->
            runCatching {
                diskCache.fileSystem.write(editor.data) { thumbnail.compress(Bitmap.CompressFormat.JPEG, CACHED_THUMBNAIL_QUALITY, outputStream()) }
                editor.commit()
            }.onFailure { editor.abort() }
        }
        return resultOf(thumbnail, size, isVideo)
    }

    /** A side [asked] for, no longer than [most]. */
    private fun side(asked: Dimension, most: Dimension): Int =
        min(asked.pxOrElse { FALLBACK_SIZE_PX }, most.pxOrElse { Int.MAX_VALUE }).coerceAtLeast(1)

    /** A video's picture too small to fill [size] is all there is of it, so nothing larger is asked for again. */
    private fun resultOf(bitmap: Bitmap, size: Size, isVideo: Boolean): FetchResult = ImageFetchResult(
        image = bitmap.asImage(),
        isSampled = !isVideo || (bitmap.width >= size.width && bitmap.height >= size.height),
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
