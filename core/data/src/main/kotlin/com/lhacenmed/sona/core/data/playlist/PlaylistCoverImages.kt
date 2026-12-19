package com.lhacenmed.sona.core.data.playlist

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.lhacenmed.sona.core.common.di.IoDispatcher
import com.lhacenmed.sona.core.data.scaledImageOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** The longest side a playlist cover is kept at - larger than the largest cover drawn, a detail header's. */
private const val MAX_SIDE_PX = 1024

private const val JPEG_QUALITY = 90

private const val DIRECTORY_NAME = "playlist_covers"

/**
 * The images playlists are given as covers - the app's own copies, so a cover never depends on a grant
 * to read someone else's file outliving the picker that gave it, nor on that file staying where it was.
 *
 * Each is decoded no larger than [MAX_SIDE_PX] a side and saved under a name of its own: a new cover is
 * a new address, so no image cache can go on showing the one it replaced.
 */
@Singleton
class PlaylistCoverImages @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val directory = File(context.filesDir, DIRECTORY_NAME)

    /** Whether [uri] is one of these copies, rather than an image still to be copied. */
    fun isOwned(uri: String): Boolean = ownedFile(uri) != null

    /** Copies the image at [sourceUri] in, and returns the copy's address. */
    suspend fun import(sourceUri: String): String = withContext(ioDispatcher) {
        val bitmap = scaledImageOf(context, Uri.parse(sourceUri), MAX_SIDE_PX) ?: error("Could not read $sourceUri")
        try {
            // Transparency would turn black as a JPEG, so only an image that has none is compressed as one.
            val format = if (bitmap.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            directory.mkdirs()
            val file = File(directory, UUID.randomUUID().toString())
            val isWritten = file.outputStream().use { bitmap.compress(format, JPEG_QUALITY, it) }
            if (!isWritten) {
                file.delete()
                error("Could not write $file")
            }
            Uri.fromFile(file).toString()
        } finally {
            bitmap.recycle()
        }
    }

    /** Deletes [uri]'s copy. An address that is not one of these copies is left alone. */
    suspend fun delete(uri: String) {
        val file = ownedFile(uri) ?: return
        withContext(ioDispatcher) { file.delete() }
    }

    private fun ownedFile(uri: String): File? {
        val parsed = Uri.parse(uri)
        if (parsed.scheme != "file") return null
        return parsed.path?.let(::File)?.takeIf { it.parentFile == directory }
    }
}
