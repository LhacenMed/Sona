package com.lhacenmed.sona.core.data.artist

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.lhacenmed.sona.core.common.di.IoDispatcher
import com.lhacenmed.sona.core.common.storage.bytesOnDisk
import com.lhacenmed.sona.core.data.scaledImageOf
import com.lhacenmed.sona.core.database.dao.ArtistPictureDao
import com.lhacenmed.sona.core.database.entity.ArtistPictureEntity
import com.lhacenmed.sona.core.database.stableIdOf
import com.lhacenmed.sona.core.datastore.LibrarySettings
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** The longest side a picture is kept at: Deezer's largest, and more than any cover drawn. */
private const val MAX_SIDE_PX = 1200

private const val JPEG_QUALITY = 90

private const val DIRECTORY_NAME = "artist_pictures"

/** What the picture of the channel [name] is kept by, among the artists': no artist's own id, one made from a name as this is. */
fun channelPictureIdOf(name: String): Long = stableIdOf("channel", name)

/**
 * The pictures found for artists - and, by [channelPictureIdOf], for the channels videos are from - or chosen by the user, shown in place of their albums' covers - see [uris]. The app's own copies, so they show
 * offline, each under a name of its own: a new picture is a new address, which no image cache shows the old one for.
 *
 * Kept out of Android's backup, whose small allowance they would fill.
 */
@Singleton
class ArtistPictures @Inject constructor(
    private val dao: ArtistPictureDao,
    librarySettings: LibrarySettings,
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val directory = File(context.noBackupFilesDir, DIRECTORY_NAME)

    /** Each artist's picture, by the artist's id - only those the user chose while they want no others. */
    val uris: Flow<Map<Long, String>> = combine(dao.observeAll(), librarySettings.showsArtistPictures.flow) { pictures, isShown ->
        buildMap {
            pictures.filter { isShown || it.isChosen }.forEach { picture -> picture.uri?.takeIf(::exists)?.let { put(picture.artistId, it) } }
        }
    }.distinctUntilChanged().flowOn(ioDispatcher)

    /** The artists whose picture the user chose, which is never replaced by one found. */
    val chosenArtistIds: Flow<Set<Long>> = dao.observeAll()
        .map { pictures -> pictures.filter(::isKeptChoice).mapTo(HashSet()) { it.artistId } as Set<Long> }
        .distinctUntilChanged().flowOn(ioDispatcher)

    /** The room they take on the device. Blocks. */
    fun bytesOnDisk(): Long = directory.bytesOnDisk()

    private val _openedArtistId = MutableStateFlow<Long?>(null)

    /** The artist last opened, whose picture is looked for before any other's. */
    val openedArtistId: StateFlow<Long?> = _openedArtistId.asStateFlow()

    fun onArtistOpened(artistId: Long) {
        _openedArtistId.value = artistId
    }

    private val _openedChannel = MutableStateFlow<String?>(null)

    /** The channel last opened, by its name. */
    val openedChannel: StateFlow<String?> = _openedChannel.asStateFlow()

    fun onChannelOpened(name: String) {
        _openedChannel.value = name
    }

    /** When each artist was last looked for, by its id - leaving out one whose picture is gone, as after a restore: see [goneFrom]. */
    suspend fun checkedAt(): Map<Long, Long> = withContext(ioDispatcher) {
        dao.getAll().filter { hasFile(it) || it.uri == null && it.sourceUrl == null }.associate { it.artistId to it.checkedAt }
    }

    /** Where the picture found for [artistId] was, its copy gone - as after a restore: read there again, it is not looked for. */
    suspend fun goneFrom(artistId: Long): String? = withContext(ioDispatcher) {
        dao.get(artistId)?.takeUnless(::hasFile)?.sourceUrl
    }

    /** Every artist's picture, for a backup - one still to be read again from where it was, too. */
    suspend fun kept(): List<ArtistPictureEntity> = withContext(ioDispatcher) { dao.getAll().filter { it.sourceUrl != null || hasFile(it) } }

    /** Notes that [artistId]'s picture is the one at [sourceUrl], for it to be read from there - a backup's, which carries none. */
    suspend fun restoreFound(artistId: Long, sourceUrl: String) =
        dao.upsert(ArtistPictureEntity(artistId, uri = null, sourceUrl, System.currentTimeMillis()))

    /**
     * Keeps the picture at [sourceUrl] as [artistId]'s, its bytes read by [download] only where it is not the one it has.
     * False where there is no picture to read there.
     */
    suspend fun keep(artistId: Long, sourceUrl: String, download: suspend (String) -> ByteArray?): Boolean = withContext(ioDispatcher) {
        val kept = dao.get(artistId)
        val keptUri = kept?.uri?.takeIf { kept.sourceUrl == sourceUrl && exists(it) }
        val uri = keptUri ?: download(sourceUrl)?.let { save(it, directory) } ?: return@withContext false
        // Chosen by the user while this one was being read.
        if (dao.get(artistId)?.let(::isKeptChoice) == true) {
            if (uri != kept?.uri) deleteFile(uri)
            return@withContext true
        }
        dao.upsert(ArtistPictureEntity(artistId, uri, sourceUrl, System.currentTimeMillis()))
        if (uri != kept?.uri) kept?.uri?.let(::deleteFile)
        true
    }

    /** Notes that no picture was found for [artistId], which keeps the one it has. */
    suspend fun keepNone(artistId: Long) = withContext(ioDispatcher) {
        val kept = dao.get(artistId)?.takeIf(::hasFile)
        dao.upsert(ArtistPictureEntity(artistId, kept?.uri, kept?.sourceUrl, System.currentTimeMillis()))
    }

    /** [bytes]' image as an artist would be shown by it, kept aside until it is chosen or discarded. Null where they are no image. */
    suspend fun preview(bytes: ByteArray): String? = withContext(ioDispatcher) { save(bytes, context.cacheDir) }

    /** Shows [artistId] by [preview] from now on - see [preview]. */
    suspend fun choose(artistId: Long, preview: String) {
        choose(artistId, checkNotNull(fileOf(preview)))
        discard(preview)
    }

    /** Shows [artistId] by a copy of [image] from now on: one already as [preview] makes it, as a backup's is. */
    suspend fun choose(artistId: Long, image: File) = withContext(ioDispatcher) {
        directory.mkdirs()
        val uri = Uri.fromFile(image.copyTo(File(directory, UUID.randomUUID().toString()))).toString()
        val replaced = dao.get(artistId)?.uri
        dao.upsert(ArtistPictureEntity(artistId, uri, sourceUrl = null, System.currentTimeMillis()))
        replaced?.let(::deleteFile)
        Unit
    }

    suspend fun discard(preview: String) = withContext(ioDispatcher) { deleteFile(preview) }

    suspend fun delete(artistId: Long) = withContext(ioDispatcher) {
        val uri = dao.get(artistId)?.uri
        dao.delete(artistId)
        uri?.let(::deleteFile)
        Unit
    }

    /** Writes [bytes]' image into [directory], cut square, and returns its address - null where they are no image. */
    private fun save(bytes: ByteArray, directory: File): String? {
        directory.mkdirs()
        val file = File(directory, UUID.randomUUID().toString())
        return runCatching {
            file.writeBytes(bytes)
            val image = checkNotNull(scaledImageOf(context, Uri.fromFile(file), MAX_SIDE_PX))
            val side = minOf(image.width, image.height)
            // In a tall photo, the face is towards the top.
            val square = Bitmap.createBitmap(image, (image.width - side) / 2, (image.height - side) / 4, side, side)
            check(file.outputStream().use { square.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) })
            Uri.fromFile(file).toString()
        }.onFailure { file.delete() }.getOrNull()
    }

    /** Whether the user chose [picture] and it is still there - gone after a restore, one is found again. */
    private fun isKeptChoice(picture: ArtistPictureEntity): Boolean = picture.isChosen && hasFile(picture)

    private fun hasFile(picture: ArtistPictureEntity): Boolean = picture.uri?.let(::exists) == true

    private fun exists(uri: String): Boolean = fileOf(uri)?.exists() == true

    private fun deleteFile(uri: String) {
        fileOf(uri)?.delete()
    }

    private fun fileOf(uri: String): File? = Uri.parse(uri).path?.let(::File)
}
