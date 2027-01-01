package com.lhacenmed.sona.feature.scanner

import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistCreditsTest {

    private val separated = ArtistCredits(separatesArtists = true)

    @Test
    fun partsAListOfArtists_whateverElseTheLibraryHolds() {
        assertEquals(listOf("Sidi", "Loubabe", "Ediye"), separated.artistsOf("Sidi, Loubabe & Ediye"))
        assertEquals(listOf("Justin Bieber", "Benny Blanco", "Billie Eilish"), separated.artistsOf("Justin Bieber, Benny Blanco & Billie Eilish"))
        assertEquals(listOf("A", "B"), separated.artistsOf("A & B"))
        assertEquals(listOf("A", "B"), separated.artistsOf("A + B"))
        assertEquals(listOf("A", "B"), separated.artistsOf("A/B"))
    }

    @Test
    fun partsAnArtistNamedWithTheFromTheOthers() {
        assertEquals(listOf("Metro Boomin", "The Weeknd", "21 Savage"), separated.artistsOf("Metro Boomin, The Weeknd & 21 Savage"))
        assertEquals(listOf("Metro Boomin", "The Weeknd", "21 Savage"), separated.artistsOf("Metro Boomin, The Weeknd, 21 Savage"))
        assertEquals(listOf("Ariana Grande", "The Weeknd"), separated.artistsOf("Ariana Grande & The Weeknd"))
        assertEquals(listOf("Justin Bieber", "The Kid LAROI"), separated.artistsOf("Justin Bieber, The Kid LAROI"))
        assertEquals(listOf("Future", "Metro Boomin", "The Weeknd"), separated.artistsOf("Future, Metro Boomin & The Weeknd"))
        assertEquals(listOf("The Weeknd", "Playboi Carti", "Madonna"), separated.artistsOf("The Weeknd, Playboi Carti & Madonna"))
    }

    @Test
    fun tellsABandFromAnArtistByWhereElseTheyAreCredited() {
        val library = listOf("Hamada Helal & The Nomads", "The Nomads", "Dimi Mint Abba & The Griots", "Sidi, The Singers")
        val credits = ArtistCredits(separatesArtists = true, library)
        assertEquals(listOf("Hamada Helal", "The Nomads"), credits.artistsOf("Hamada Helal & The Nomads"))
        assertEquals(listOf("Loubabe", "The Singers"), credits.artistsOf("Loubabe & The Singers"))
        assertEquals(listOf("Dimi Mint Abba & The Griots"), credits.artistsOf("Dimi Mint Abba & The Griots"))
    }

    @Test
    fun keepsANameWholeInAListOfOthers() {
        assertEquals(listOf("Tyler, The Creator", "Kali Uchis"), separated.artistsOf("Tyler, The Creator & Kali Uchis"))
        assertEquals(listOf("A\$AP Rocky", "Tyler, The Creator", "Skepta"), separated.artistsOf("A\$AP Rocky, Tyler, The Creator & Skepta"))
        assertEquals(listOf("Drake", "Earth, Wind & Fire"), separated.artistsOf("Drake, Earth, Wind & Fire"))
        assertEquals(listOf("Lauryn Hill", "Bob Marley & The Wailers"), separated.artistsOf("Lauryn Hill, Bob Marley & The Wailers"))
        assertEquals(listOf("Sly & The Family Stone", "Prince"), separated.artistsOf("Sly & The Family Stone & Prince"))
    }

    @Test
    fun partsAtAnArabicComma() {
        assertEquals(listOf("سيدي", "لبابة"), separated.artistsOf("سيدي، لبابة"))
    }

    @Test
    fun alwaysPartsACreditAtASeparatorOnlyFoundBetweenArtists() {
        assertEquals(listOf("Conor Maynard", "The Vamps"), separated.artistsOf("Conor Maynard × The Vamps"))
        assertEquals(listOf("Drake", "Rihanna"), separated.artistsOf("Drake feat. Rihanna"))
        assertEquals(listOf("Calvin Harris", "Dua Lipa"), separated.artistsOf("Calvin Harris x Dua Lipa"))
        assertEquals(listOf("Artist", "Guest"), separated.artistsOf("Artist (feat. Guest)"))
    }

    @Test
    fun keepsANameThatOnlyLooksLikeSeveral() {
        listOf(
            "Earth, Wind & Fire",
            "Simon & Garfunkel",
            "AC/DC",
            "Tyler, The Creator",
            "Florence + The Machine",
            "Kool & The Gang",
            "Lil Nas X",
        ).forEach { name -> assertEquals(listOf(name), separated.artistsOf(name)) }
    }

    @Test
    fun keepsANameWholeAmongJoinedArtists() {
        assertEquals(listOf("Drake", "Earth, Wind & Fire"), separated.artistsOf("Drake feat. Earth, Wind & Fire"))
    }

    @Test
    fun keepsEveryCreditWholeWhileArtistsAreNotSeparated() {
        val credit = "Justin Bieber, Benny Blanco & Billie Eilish"
        assertEquals(listOf(credit), ArtistCredits(separatesArtists = false).artistsOf(credit))
    }
}
