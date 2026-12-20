package com.lhacenmed.sona.open

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.IntentCompat

/** A track or a video another app asked Sona to play - see [OpenMediaActivity] - by its address and its name. */
internal class OpenedMedia(val uri: Uri, val title: String, val isVideo: Boolean)

/**
 * What [intent] asks to be played: the file a file manager's "Open with" names, or the one a share sends. Its title is
 * its file's name until its tags are read; it is a video by the type the asking app gives it, or its own address does.
 * Null for an intent with no file in it.
 */
internal fun Context.openedMediaOf(intent: Intent): OpenedMedia? {
    val uri = when (intent.action) {
        Intent.ACTION_VIEW -> intent.data
        Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        else -> null
    } ?: return null
    val name = displayNameOf(uri)
    val type = intent.type?.takeUnless { it == "*/*" }
        ?: runCatching { contentResolver.getType(uri) }.getOrNull()
        ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
    return OpenedMedia(uri, title = name.substringBeforeLast('.').ifBlank { name }, isVideo = type?.startsWith("video/") == true)
}

/** The name the file goes by where it is kept - or, where its keeper gives none, the end of its address. */
private fun Context.displayNameOf(uri: Uri): String {
    val shownName = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()
    return shownName?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()
}

/**
 * Where [uri]'s file lies on the device: its own path, or as the device's media index lists it - found by its name and size,
 * as an app opening it through a provider of its own gives no path. Null for a file the index does not list - one inside
 * an archive, or in a hidden folder - or cannot tell apart from another.
 */
internal fun Context.devicePathOf(uri: Uri): String? = if (uri.scheme == ContentResolver.SCHEME_FILE) uri.path else runCatching {
    val (name, size) = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) to cursor.getLong(1) else null }
        ?: return null
    contentResolver.query(
        MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
        arrayOf(MediaStore.MediaColumns.DATA),
        "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.SIZE} = ?",
        arrayOf(name, size.toString()),
        null,
    )?.use { cursor -> if (cursor.count == 1 && cursor.moveToFirst()) cursor.getString(0) else null }
}.getOrNull()
