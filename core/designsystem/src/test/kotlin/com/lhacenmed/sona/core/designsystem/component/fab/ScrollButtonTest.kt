package com.lhacenmed.sona.core.designsystem.component.fab

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.R
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.ProvideWindowOverlays
import com.lhacenmed.sona.core.designsystem.component.WindowOverlayLayer
import com.lhacenmed.sona.core.designsystem.component.WindowOverlays
import com.lhacenmed.sona.core.designsystem.component.screen.PlayingRow
import com.lhacenmed.sona.core.designsystem.component.screen.screenList
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
class ScrollButtonTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `a changed playing row and a returning list always use the current target`() {
        val overlays = WindowOverlays()
        val state = LazyListState()
        var row by mutableStateOf(PlayingRow(80, false))
        var destination = -1
        rule.setContent {
            CompositionLocalProvider(LocalBottomContentPadding provides 0.dp) {
                ProvideWindowOverlays(overlays) {
                    FloatingActionButtonStack {
                        LazyColumn(
                            state = state,
                            modifier = Modifier.fillMaxSize().screenList(
                                state,
                                playingRow = { row },
                                scrollToTop = { destination = 0 },
                                scrollToRow = { destination = it },
                            ),
                        ) {
                            items(100) { Box(Modifier.height(64.dp)) }
                        }
                    }
                }
                WindowOverlayLayer(overlays)
            }
        }
        val playing = rule.onNodeWithContentDescription(rule.activity.getString(R.string.fab_scroll_to_playing))
        val top = rule.onNodeWithContentDescription(rule.activity.getString(R.string.fab_scroll_to_top))
        playing.performClick()
        rule.runOnIdle { assertEquals(80, destination) }
        rule.runOnIdle { row = PlayingRow(82, false) }
        playing.performClick()
        rule.runOnIdle { assertEquals(82, destination) }
        rule.runOnIdle { state.requestScrollToItem(30) }
        top.performClick()
        rule.runOnIdle { assertEquals(0, destination) }
        rule.runOnIdle { row = PlayingRow(90, false) }
        rule.runOnIdle { state.requestScrollToItem(0) }
        playing.performClick()
        rule.runOnIdle { assertEquals(90, destination) }
    }
}
