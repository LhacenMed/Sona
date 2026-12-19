package com.lhacenmed.sona.feature.tageditor.artist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtistPictureLookupTest {

    @Test
    fun applesAlbumCover_isNotTheArtistsPicture() {
        fun page(path: String) = """<meta property="og:image" content="https://is1-ssl.mzstatic.com/image/thumb/$path/1200x630cw.png">"""
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Features125/v4/a.jpg/1200x1200cc.jpg",
            ArtistPictureLookup.applePictureIn(page("Features125/v4/a.jpg")),
        )
        assertNull(ArtistPictureLookup.applePictureIn(page("Music211/v4/artwork.jpg")))
    }
}
