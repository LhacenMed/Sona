package com.lhacenmed.sona.core.designsystem.component.cover

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Size
import coil3.disk.DiskCache
import com.lhacenmed.sona.core.common.cover.shrunkToFill
import kotlin.math.max
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The sides a picture is made and kept at. One is shared by every size a cover is drawn at up to it: rows and tiles, grids, a header. */
private val KeptSides = intArrayOf(360, 720, 1440)

/** How finely a picture is kept - fine enough that the copy read back looks as the one made did. */
private const val KEPT_QUALITY = 90

/**
 * The covers that take work to make - a frame of a video, a collage of others - each made once and kept in Coil's disk cache, for every
 * size it is ever drawn at: read back smaller from the one kept, never made again for another size. Asked for in several places at
 * once, it is made in one and read in the rest.
 */
internal object MadePictures {
    private class Making(val mutex: Mutex = Mutex(), var waiting: Int = 0)

    /** What is being made now, by its key. */
    private val making = HashMap<String, Making>()

    /**
     * The picture [key] names, just large enough to fill [size] - or as large as it is: the one kept in [cache], else the one [make]
     * makes to fill the side it is given, kept from then on. Drawn from [config]'s bitmaps where it was kept. Null where [make] has none.
     */
    suspend fun get(cache: DiskCache?, key: String, size: Size, config: Bitmap.Config, make: suspend (side: Int) -> Bitmap?): Bitmap? {
        val asked = max(size.width, size.height)
        val sides = KeptSides.filter { it >= asked }.ifEmpty { listOf(asked) }
        fun kept() = sides.firstNotNullOfOrNull { side -> cache?.read("$key:$side", size, config) }
        return kept() ?: alone(key) {
            // Made while this waited.
            kept() ?: make(sides.first())?.let { made ->
                cache?.keep("$key:${sides.first()}", made)
                made.shrunkToFill(size)
            }
        }
    }

    private suspend fun <T> alone(key: String, block: suspend () -> T): T {
        val current = synchronized(making) { making.getOrPut(key, ::Making).also { it.waiting++ } }
        try {
            return current.mutex.withLock { block() }
        } finally {
            synchronized(making) { if (--current.waiting == 0) making -= key }
        }
    }
}

/**
 * The picture kept as [key], decoded no larger than fills [size]. Here rather than by Coil, which would take the copy read small for
 * the whole picture, and show it enlarged wherever a large one is drawn.
 */
private fun DiskCache.read(key: String, size: Size, config: Bitmap.Config): Bitmap? = openSnapshot(key)?.use { snapshot ->
    val path = snapshot.data.toString()
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, options)
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    val scale = max(size.width / options.outWidth.toDouble(), size.height / options.outHeight.toDouble()).coerceAtMost(1.0)
    options.inJustDecodeBounds = false
    options.inPreferredConfig = config
    // Whole halves skipped as it is read, and what is left scaled as it is decoded.
    options.inSampleSize = Integer.highestOneBit((1 / scale).toInt().coerceAtLeast(1))
    val left = scale * options.inSampleSize
    if (left < 1) {
        options.inScaled = true
        options.inDensity = Int.MAX_VALUE
        options.inTargetDensity = (left * Int.MAX_VALUE).toInt()
    }
    BitmapFactory.decodeFile(path, options)?.apply { density = Bitmap.DENSITY_NONE }
}

private fun DiskCache.keep(key: String, picture: Bitmap) {
    val editor = openEditor(key) ?: return
    // A collage's gaps are clear, which JPEG would fill in.
    @Suppress("DEPRECATION") // WEBP is what it was called before Android 11 told its two kinds apart.
    val format = when {
        !picture.hasAlpha() -> Bitmap.CompressFormat.JPEG
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> Bitmap.CompressFormat.WEBP_LOSSY
        else -> Bitmap.CompressFormat.WEBP
    }
    runCatching {
        fileSystem.write(editor.data) { check(picture.compress(format, KEPT_QUALITY, outputStream())) }
        editor.commit()
    }.onFailure { editor.abort() }
}
