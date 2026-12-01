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
    fun `a language Sona is not in falls back to English`() = assertEquals(english, followed("es-ES"))

    @Test
    fun `a later device language Sona is in comes before English`() = assertEquals(arabic, followed("es-ES", "ar-MA"))

    @Test
    fun `another region of a language Sona is in is that language`() = assertEquals(english, followed("en-GB"))

    @Test
    fun `the device's own region is chosen where Sona has it`() = assertEquals(portuguese, followed("pt-PT"))

    @Test
    fun `no device language at all is English`() = assertEquals(english, followed())
}
