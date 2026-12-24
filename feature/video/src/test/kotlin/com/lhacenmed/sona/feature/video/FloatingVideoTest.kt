package com.lhacenmed.sona.feature.video

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
class FloatingVideoTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val placement = VideoPlacement()
    private var expanded = 0
    private var closed = 0

    @Before
    fun show() {
        runBlocking { placement.expansion.snapTo(0f) }
        rule.setContent {
            Box(
                Modifier.fillMaxSize().onSizeChanged {
                    placement.window = it.toSize()
                    placement.picture = { placement.fitted(16f / 9) }
                    placement.room = { Rect(Offset(20f, 20f), Offset(it.width - 20f, it.height - 60f)) }
                },
            ) {
                FloatingVideo(placement, isPlaying = false, onTogglePlayPause = {}, onListen = {}, onSkipNext = null, onExpand = { expanded++ }, onClose = { closed++ }) {}
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `tapped once it shows its controls, twice it opens out`() {
        rule.onRoot().performTouchInput { click(placement.floating().center) }
        // A tap is one only once a second can no longer follow it.
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithContentDescription("Play", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(0, expanded)

        rule.onRoot().performTouchInput { doubleClick(placement.floating().center) }
        rule.waitForIdle()
        assertEquals(1, expanded)
        assertEquals(0, closed)
    }

    @Test
    fun `pinched apart it grows, and together it shrinks`() {
        val first = placement.floating()
        val near = Offset(12f, 0f)
        rule.onRoot().performTouchInput { pinch(first.center - near, first.center - near * 4f, first.center + near, first.center + near * 4f) }
        rule.waitForIdle()
        val larger = placement.floating()
        assertTrue(larger.width > first.width * 1.2f)
        rule.onRoot().performTouchInput { pinch(larger.center - near * 4f, larger.center - near, larger.center + near * 4f, larger.center + near) }
        rule.waitForIdle()
        assertTrue(placement.floating().width < larger.width * 0.8f)
    }

    @Test
    fun `made mini its controls go, and one tap opens it back up without them`() {
        val first = placement.floating()
        rule.onRoot().performTouchInput { click(placement.floating().center) }
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithContentDescription("Play", useUnmergedTree = true).assertIsDisplayed()
        val near = Offset(12f, 0f)
        rule.onRoot().performTouchInput { pinch(first.center - near * 4f, first.center - near, first.center + near * 4f, first.center + near) }
        rule.waitForIdle()
        assertTrue(placement.isMini && placement.floating().width < first.width * 0.5f)
        rule.onNodeWithContentDescription("Play", useUnmergedTree = true).assertDoesNotExist()

        rule.onRoot().performTouchInput { click(placement.floating().center) }
        rule.waitForIdle()
        assertEquals(first.width, placement.floating().width, 1f)
        rule.onNodeWithContentDescription("Play", useUnmergedTree = true).assertDoesNotExist()
        assertEquals(0, expanded)
    }

    @Test
    fun `pulled by its free corner it grows, from just outside it too`() {
        val first = placement.floating()
        rule.onRoot().performTouchInput { swipe(first.topRight + Offset(4f, -4f), first.topRight + Offset(60f, -40f)) }
        rule.waitForIdle()
        assertTrue(placement.floating().width > first.width * 1.1f)
        assertEquals(first.left, placement.floating().left, 1f)
    }
}
