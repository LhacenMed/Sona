package com.lhacenmed.sona.feature.tageditor.artist

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.common.di.IoDispatcher
import com.lhacenmed.sona.core.data.artist.ArtistPictures
import com.lhacenmed.sona.feature.tageditor.net.Http
import com.lhacenmed.sona.feature.tageditor.net.attempt
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private val FullPictureTimeout = 15.seconds

/** How a picture found on the web was picked: as it is, as Google's small copy of it, or not at all. */
internal enum class PickedImage { FULL, SMALL, UNREADABLE }

/** The picture being chosen for an artist - see [ArtistPictureSheet]. What is chosen is kept even as its screen closes. */
@HiltViewModel
internal class ArtistPictureViewModel @Inject constructor(
    private val artistPictures: ArtistPictures,
    @ApplicationContext private val context: Context,
    @ApplicationScope private val applicationScope: CoroutineScope,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    /** The picture picked and not used yet, just as the artist would be shown by it. */
    var picked: String? by mutableStateOf(null)
        private set

    fun isChosen(artistId: Long): Flow<Boolean> = artistPictures.chosenArtistIds.map { artistId in it }

    /** Picks the device's [image]. False where it cannot be read. */
    suspend fun pick(image: Uri): Boolean =
        pick(withContext(ioDispatcher) { attempt { context.contentResolver.openInputStream(image)?.use { it.readBytes() } } })

    /** Picks [image] - or Google's small copy of it, where its site is too slow, or shows it to no one but Google. */
    suspend fun pick(image: FoundImage): PickedImage = when {
        pick(withTimeoutOrNull(FullPictureTimeout) { Http.bytes(image.url) }) -> PickedImage.FULL
        pick(Http.bytes(image.thumbnailUrl)) -> PickedImage.SMALL
        else -> PickedImage.UNREADABLE
    }

    private suspend fun pick(bytes: ByteArray?): Boolean {
        val preview = bytes?.let { artistPictures.preview(it) } ?: return false
        discard()
        picked = preview
        return true
    }

    fun use(artistId: Long) {
        val preview = picked ?: return
        picked = null
        applicationScope.launch { artistPictures.choose(artistId, preview) }
    }

    fun useAutomatic(owner: PictureOwner) {
        applicationScope.launch {
            artistPictures.delete(owner.id)
            // Looked for before any other's, and on mobile data too.
            if (owner.isChannel) artistPictures.onChannelOpened(owner.name) else artistPictures.onArtistOpened(owner.id)
        }
    }

    fun discard() {
        val preview = picked ?: return
        picked = null
        applicationScope.launch { artistPictures.discard(preview) }
    }
}
