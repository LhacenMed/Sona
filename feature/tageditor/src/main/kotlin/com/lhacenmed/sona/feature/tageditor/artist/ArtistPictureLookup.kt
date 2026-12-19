package com.lhacenmed.sona.feature.tageditor.artist

import com.lhacenmed.sona.feature.scanner.ArtistCredits
import com.lhacenmed.sona.feature.tageditor.lookup.TrackMatcher
import com.lhacenmed.sona.feature.tageditor.net.Http
import com.lhacenmed.sona.feature.tageditor.net.objects
import com.lhacenmed.sona.feature.tageditor.net.string
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import org.json.JSONObject

/** The picture found for an artist, if any. [isComplete] is false where a source could not be asked. */
internal class ArtistPictureAnswer(val url: String?, val isComplete: Boolean)

/**
 * Finds an artist's picture on the web, by what tells them from everyone else of their name: the songs the library has by
 * them. Each source is asked only where the one before had none:
 *
 * 1. Deezer, for the artist credited on one of those songs, guests included: the picture they go by now, 1200 px a side.
 * 2. Apple Music, the same way.
 * 3. Deezer, by name alone - only where exactly one artist there has it.
 *
 * Several artists kept as one - "Billie Eilish & Justin Bieber", where the library does not separate them - are looked for
 * as a duo by that name, never as one of them alone. Where no catalogue has them, the user can choose a picture from a web
 * search - see [ArtistPictureSheet] - where nothing tells the app which one is right.
 */
internal object ArtistPictureLookup {
    private const val DEEZER = "https://api.deezer.com"
    private const val ITUNES = "https://itunes.apple.com"

    /** The songs an artist is looked for by: one not in a catalogue leaves another to try. */
    const val SONGS_ASKED = 3

    /** The recordings of one song whose credits are read: the first is often all it takes. */
    private const val RECORDINGS_READ = 2

    /** Apple answers some 20 searches a minute. */
    private val ItunesPace = 3.seconds

    private const val SIZE = "1200x1200"

    /** What Deezer's address for an artist without a picture holds: the hash of nothing, or no hash at all. */
    private val DeezerNoPicture = Regex("d41d8cd98f00b204e9800998ecf8427e|/artist//")
    private val DeezerSize = Regex("""/\d+x\d+-""")

    private val AppleSharedPicture = Regex("""<meta property="og:image" content="([^"]+)"""")
    private val AppleSize = Regex("""/[^/]+$""")

    /** An album's cover, which Apple Music gives an artist without a picture. */
    private val AppleAlbumCover = Regex("""/Music\d*/""")

    private val credits = ArtistCredits(separatesArtists = true)

    /** Whether every source asked so far answered. */
    private class Asking(val artist: String) {
        var isComplete = true
        val key = TrackMatcher.normalize(artist)

        fun names(name: String) = key.isNotEmpty() && TrackMatcher.normalize(name) == key

        /** [answer], noted where there is none: the source could not be reached, or would not answer. */
        fun <T : Any> noted(answer: T?): T? = answer.also { if (it == null) isComplete = false }
    }

    suspend fun search(artist: String, songTitles: List<String>): ArtistPictureAnswer {
        val asking = Asking(artist)
        val titles = songTitles.filter { TrackMatcher.baseTitle(it).isNotEmpty() }.distinctBy(TrackMatcher::baseTitle).take(SONGS_ASKED)
        val picture = titles.firstNotNullOfOrNull { asking.deezerBySong(it) }
            // Apple credits a song to its artists as one name, with the page of the first alone.
            ?: titles.takeIf { credits.artistsOf(artist).size == 1 }?.firstNotNullOfOrNull { asking.appleBySong(it) }
            ?: asking.deezerByName()
        return ArtistPictureAnswer(picture, asking.isComplete)
    }

    private suspend fun Asking.deezerBySong(title: String): String? {
        val song = TrackMatcher.baseTitle(title)
        val name = artist.replace('"', ' ')
        val recordings = listOf("""artist:"$name" track:"${title.replace('"', ' ')}"""", "$name $song").firstNotNullOfOrNull { query ->
            deezer("search?limit=10&q=${Http.encode(query)}")?.objects("data")
                ?.filter { TrackMatcher.baseTitle(it.string("title")) == song }
                ?.ifEmpty { null }
        }.orEmpty()
        recordings.firstNotNullOfOrNull { deezerPictureOf(it.optJSONObject("artist")) }?.let { return it }
        // Not whose song it is, then: one of those it is credited to, whom only the song itself lists.
        return recordings.take(RECORDINGS_READ).firstNotNullOfOrNull { recording ->
            deezer("track/${recording.string("id")}")?.objects("contributors")?.firstNotNullOfOrNull { deezerPictureOf(it) }
        }
    }

    private suspend fun Asking.deezerByName(): String? =
        deezer("search/artist?limit=10&q=${Http.encode(artist)}")?.objects("data")
            ?.filter { names(it.string("name")) }
            ?.singleOrNull()
            ?.let { deezerPictureOf(it) }

    /** Over its quota, Deezer still answers - with an error. */
    private suspend fun Asking.deezer(path: String): JSONObject? = noted(Http.json("$DEEZER/$path")?.takeUnless { it.has("error") })

    /** The picture of [found], where that is the artist asked for and has one. */
    private fun Asking.deezerPictureOf(found: JSONObject?): String? =
        found?.takeIf { names(it.string("name")) }?.string("picture_xl")
            ?.takeUnless { it.isEmpty() || DeezerNoPicture.containsMatchIn(it) }
            ?.let { DeezerSize.replace(it, "/$SIZE-") }

    private suspend fun Asking.appleBySong(title: String): String? {
        val song = TrackMatcher.baseTitle(title)
        delay(ItunesPace)
        val page = noted(Http.json("$ITUNES/search?entity=song&limit=10&term=${Http.encode("$artist $song")}"))?.objects("results")
            ?.firstOrNull { names(it.string("artistName")) && TrackMatcher.baseTitle(it.string("trackName")) == song }
            ?.string("artistViewUrl")?.ifEmpty { null }
            ?: return null
        return noted(Http.text(page))?.let(::applePictureIn)
    }

    /** The artist's picture an Apple Music [page] is shared with - cut square, at the size asked for. */
    internal fun applePictureIn(page: String): String? =
        AppleSharedPicture.find(page)?.groupValues?.get(1)
            ?.takeIf { "mzstatic.com/image/thumb/" in it && !AppleAlbumCover.containsMatchIn(it) }
            ?.let { AppleSize.replace(it, "/${SIZE}cc.jpg") }
}
