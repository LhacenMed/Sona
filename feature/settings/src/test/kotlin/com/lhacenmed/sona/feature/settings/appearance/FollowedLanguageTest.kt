package com.lhacenmed.sona.feature.settings.appearance

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class FollowedLanguageTest {
    private val english = Locale.forLanguageTag("en-US")
    private val arabic = Locale.forLanguageTag("ar")
    private val brazilian = Locale.forLanguageTag("pt-BR")
    private val portuguese = Locale.forLanguageTag("pt-PT")
    private val languages = listOf(english, arabic, brazilian, portuguese)

    private fun followed(vararg system: String) = followedLanguage(system.map(Locale::forLanguageTag), languages)

    @Test
    fun `no device language Sona is in follows none of them`() = assertEquals(null, followed("es-ES"))


    @Test
    fun `a later device language Sona is in comes before English`() = assertEquals(arabic, followed("es-ES", "ar-MA"))

    @Test
    fun `another region of a language Sona is in is that language`() = assertEquals(english, followed("en-GB"))

    @Test
    fun `the device's own region is chosen where Sona has it`() = assertEquals(portuguese, followed("pt-PT"))

    @Test
    fun `no device language at all follows none`() = assertEquals(null, followed())

    private fun picked(language: Locale, vararg system: String) = language.inRegionOf(system.map(Locale::forLanguageTag), languages)

    @Test
    fun `a language is picked in the device's own region`() = assertEquals(Locale.forLanguageTag("ar-EG"), picked(arabic, "ar-EG"))

    @Test
    fun `a language the device does not use is picked as it is`() = assertEquals(arabic, picked(arabic, "en-US"))

    @Test
    fun `another translation of the device's language is never swapped for it`() =
        assertEquals(brazilian, picked(brazilian, "pt-PT"))

    @Test
    fun `a language picked in the device's region is shown as its translation`() =
        assertEquals(arabic, languages.bestMatchOf(Locale.forLanguageTag("ar-EG")))
}
