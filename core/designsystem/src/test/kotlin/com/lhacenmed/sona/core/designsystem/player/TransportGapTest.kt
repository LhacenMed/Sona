package com.lhacenmed.sona.core.designsystem.player

import androidx.compose.ui.unit.Density
import org.junit.Assert.assertTrue
import org.junit.Test

class TransportGapTest {
    /** One pixel over, and Material's group puts its last button, repeat, away in a menu. */
    @Test
    fun `whatever the screen, all five controls fit their row`() {
        for (density in listOf(1.5f, 2f, 2.625f, 2.75f, 2.8125f, 3f, 3.3f, 3.5f, 4f)) with(Density(density)) {
            val sizes = PlayerControls.BarButtonSize.roundToPx() * 2 + PlayerControls.SkipButtonSize.roundToPx() * 2 + PlayerControls.PlayButtonSize.roundToPx()
            for (width in sizes..sizes + 600) {
                val gap = PlayerControls.transportGap(width.toDp(), hasCorners = true, density = this).roundToPx()
                assertTrue("$width px at $density", sizes + gap * 4 <= width)
            }
        }
    }
}
