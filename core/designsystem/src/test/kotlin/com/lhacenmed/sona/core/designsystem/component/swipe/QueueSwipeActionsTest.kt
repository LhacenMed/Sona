package com.lhacenmed.sona.core.designsystem.component.swipe

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
class QueueSwipeActionsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun swipesFollowTheCurrentEntryAndLayoutDirection() {
        var current by mutableStateOf(true)
        var direction by mutableStateOf(LayoutDirection.Ltr)
        val actions = mutableListOf<String>()
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                SwipeActionsBox(queueSwipeActions(current, { actions.add("next") }, { actions.add("remove") }), Modifier.testTag("row")) {
                    Box(Modifier.size(180.dp, 56.dp))
                }
            }
        }
        val row = rule.onNodeWithTag("row")
        row.performTouchInput { swipeRight() }
        rule.waitForIdle()
        row.performTouchInput { swipeLeft() }
        rule.runOnIdle {
            assertEquals(listOf("remove"), actions)
            current = false
            direction = LayoutDirection.Rtl
        }
        row.performTouchInput { swipeLeft() }
        rule.waitForIdle()
        row.performTouchInput { swipeRight() }
        rule.runOnIdle { assertEquals(listOf("remove", "next", "remove"), actions) }
    }
}
