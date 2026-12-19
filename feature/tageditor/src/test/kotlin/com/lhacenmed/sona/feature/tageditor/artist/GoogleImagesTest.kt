package com.lhacenmed.sona.feature.tageditor.artist

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GoogleImagesTest {

    private fun thumbnail(id: String) = """["https://encrypted-tbn0.gstatic.com/images?q\u003dtbn:$id",250,200]"""

    private fun pictures(vararg listed: String) = GoogleImages.picturesIn(JSONArray(listed.toList()).toString())

    @Test
    fun eachPicture_isReadOnceWithItsSmallCopyAndSize() {
        val picture = """["http://a.com/b.jpg?w\u003d1",1350,1800]"""
        assertEquals(
            listOf(FoundImage("https://a.com/b.jpg?w=1", "https://encrypted-tbn0.gstatic.com/images?q=tbn:1", width = 1800, height = 1350)),
            pictures(thumbnail("1"), picture, thumbnail("1"), picture),
        )
    }

    @Test
    fun everyPictureOfTheResults_isKept_andOthersOnThePageAreLeftOut() {
        val found = pictures(
            """["https://www.google.com/logo.png",10,10]""",
            thumbnail("1"), """["https://lookaside.instagram.com/seo/?id=1",900,900]""",
            "[not json",
            thumbnail("2"), """["https://a.com/small.jpg",90,90]""",
        )
        val expected = listOf("https://lookaside.instagram.com/seo/?id=1", "https://a.com/small.jpg")
        assertEquals(expected, found?.map { it.url })
    }

    @Test
    fun aPageWithNoPictures_isToldFromOneThatWasRefused() {
        assertEquals(0, GoogleImages.picturesIn("[]")?.size)
        assertNull(GoogleImages.picturesIn("null"))
        assertNull(GoogleImages.picturesIn("false"))
    }
}
