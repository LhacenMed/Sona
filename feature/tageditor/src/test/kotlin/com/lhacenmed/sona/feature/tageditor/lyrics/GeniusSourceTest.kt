package com.lhacenmed.sona.feature.tageditor.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class GeniusSourceTest {

    private val marked = "data-x=\"true\""

    private fun divsOf(html: String) = GeniusSource.divRanges(html, marked).map { (open, close) -> html.substring(open, close) }

    @Test
    fun outermostMarkedDivs_eachWithItsOwnClose() {
        val html = "<div $marked>a<div>b</div></div><p>c</p><div $marked>d</div>"
        assertEquals(listOf("<div $marked>a<div>b</div>", "<div $marked>d"), divsOf(html))
    }

    @Test
    fun markOnAnotherTag_isPassedOver() {
        // Once read in a loop that never ended, until memory ran out: the div before the span closes before its mark.
        val html = "<div>a</div><span $marked>b</span><div $marked>c</div>"
        assertEquals(listOf("<div $marked>c"), divsOf(html))
    }

    @Test
    fun markInsideAMarkedDiv_isPartOfIt() {
        val html = "<div $marked><div $marked>a</div></div>"
        assertEquals(listOf("<div $marked><div $marked>a</div>"), divsOf(html))
    }
}
