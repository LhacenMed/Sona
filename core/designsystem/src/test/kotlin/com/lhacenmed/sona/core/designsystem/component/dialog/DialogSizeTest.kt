package com.lhacenmed.sona.core.designsystem.component.dialog

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
class DialogSizeTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var room by mutableStateOf(400.dp)
    private var height = 0

    private fun show(contentHeight: Dp) = rule.setContent {
        Box(Modifier.heightIn(max = room)) {
            Box(Modifier.dialogSize(verticalMargin = 12.dp).onSizeChanged { height = it.height }) {
                Box(Modifier.fillMaxWidth().height(contentHeight))
            }
        }
    }

    private fun measuredIn(available: Dp): Dp {
        room = available
        rule.waitForIdle()
        return with(rule.density) { height.toDp() }
    }

    @Test
    fun `measured again within the height it has, it keeps it - nothing of it is cut`() {
        show(contentHeight = 140.dp)
        assertEquals(140.dp, measuredIn(400.dp))
        assertEquals(140.dp, measuredIn(140.dp))
    }

    @Test
    fun `too tall for its window, it stays clear of the edges, however often it is measured`() {
        show(contentHeight = 600.dp)
        assertEquals(376.dp, measuredIn(400.dp))
        assertEquals(376.dp, measuredIn(376.dp))
        assertEquals("a keyboard comes up", 176.dp, measuredIn(200.dp))
    }
}
