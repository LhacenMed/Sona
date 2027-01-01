package com.lhacenmed.sona.core.designsystem.component

import androidx.compose.foundation.clickable
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
class SonaMarqueeTest {
    @get:Rule
    val rule = createComposeRule()

    /** Two names on a line as wide as the first alone: a tap at the line's start says which of them is there. */
    @Test
    fun `what scrolls is tapped where it is seen, and it scrolls only once told to`() {
        var isScrolling by mutableStateOf(false)
        val tapped = mutableListOf<String>()
        rule.mainClock.autoAdvance = false
        rule.setContent {
            SonaMarquee(text = "first second", modifier = Modifier.width(100.dp).testTag("line"), isScrolling = isScrolling) {
                Row {
                    Box(Modifier.size(100.dp, 20.dp).clickable { tapped += "first" })
                    Box(Modifier.width(100.dp).height(20.dp).clickable { tapped += "second" })
                }
            }
        }
        fun tapTheStart() {
            rule.onNodeWithTag("line").performTouchInput { click(Offset(10f, centerY)) }
            rule.mainClock.advanceTimeBy(200)
        }
        // Its pause, then well past the first name's width at 30 dp a second.
        rule.mainClock.advanceTimeBy(6_000)
        tapTheStart()
        isScrolling = true
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(6_000)
        tapTheStart()
        assertEquals(listOf("first", "second"), tapped)
    }
}
