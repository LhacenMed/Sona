package com.lhacenmed.sona.core.designsystem.component

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
class TooltipTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `held, an icon button says its name for a moment, and is not tapped`() {
        var taps = 0
        rule.setContent { ProvideTooltips { SonaIconButton(onClick = { taps++ }, icon = SonaIcons.Search, contentDescription = "Search") } }
        rule.onNodeWithContentDescription("Search").performClick()
        rule.onNodeWithText("Search").assertDoesNotExist()
        assertEquals(1, taps)

        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Search").performTouchInput { longClick() }
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Search").assertIsDisplayed()
        rule.mainClock.advanceTimeBy(3_000)
        rule.onNodeWithText("Search").assertDoesNotExist()
        assertEquals(1, taps)
    }
}
