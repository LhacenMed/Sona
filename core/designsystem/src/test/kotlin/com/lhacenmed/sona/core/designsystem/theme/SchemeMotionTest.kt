package com.lhacenmed.sona.core.designsystem.theme

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.material3.ListItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.lhacenmed.sona.core.model.AppFont
import com.lhacenmed.sona.core.model.FastScrollTouchArea
import com.lhacenmed.sona.core.model.ThemeMode
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
class SchemeMotionTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun config(mode: ThemeMode) =
        ThemeConfig(mode, pureBlack = false, ThemeColors.Seed(Color.Green), AppFont.entries.first(), customFontFamily = null)

    @Test
    fun `as the theme changes, a pressable row's colours keep up with the page's`() {
        var mode by mutableStateOf(ThemeMode.DARK)
        var page = Color.Unspecified
        var row = Color.Unspecified
        rule.mainClock.autoAdvance = false
        rule.setContent {
            SonaTheme(config(mode), CoverStyle(showsCovers = true, maxResolutionPx = null, isForcedSquare = false, isRounded = true), FastScrollTouchArea.STANDARD) {
                val onPage = MaterialTheme.colorScheme.onSurface
                SideEffect { page = onPage }
                ListItem(onClick = {}) {
                    val onRow = LocalContentColor.current
                    SideEffect { row = onRow }
                }
            }
        }
        rule.mainClock.advanceTimeBy(1_000)
        val before = page
        mode = ThemeMode.LIGHT
        rule.waitForIdle()
        var last = page.red
        repeat(40) {
            rule.mainClock.advanceTimeByFrame()
            rule.waitForIdle()
            // A frame behind and little more: it follows the page, with no motion of its own.
            assertTrue("frame $it: row ${row.red}, page ${page.red}, a frame ago $last", row.red - last < 0.06f)
            last = page.red
        }
        assertTrue("the theme did change", abs(before.red - page.red) > 0.5f)
    }
}
