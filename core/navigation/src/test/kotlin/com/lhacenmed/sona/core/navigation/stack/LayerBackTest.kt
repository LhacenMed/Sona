package com.lhacenmed.sona.core.navigation.stack

import android.os.Build
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
class LayerBackTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var left = 0f
    private val back = LayerBack(left = { left })
    private var closed = 0
    private var under by mutableStateOf<@Composable () -> Unit>({})

    private val layer get() = with(back) { Density(1f).layer(1000f, 2000f) }
    private val screens get() = back.screens

    @Before
    fun show() {
        rule.setContent {
            under()
            LayerBackHandler(back, isEnabled = true) { closed++ }
        }
    }

    private fun event(progress: Float, y: Float) = BackEventCompat(touchX = 0f, touchY = y, progress = progress, swipeEdge = BackEventCompat.EDGE_LEFT)

    private fun pull() {
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.dispatchOnBackStarted(event(0f, y = 500f)) }
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.dispatchOnBackProgressed(event(0.6f, y = 900f)) }
        rule.waitForIdle()
    }

    @Test
    fun `the layer follows the finger with the screens under it, and taken back fills the window again, however often`() {
        repeat(2) {
            pull()
            assertTrue(layer.scale < 1f)
            assertTrue("it follows the finger down", layer.y > 0f)
            assertEquals("neither moves aside: it goes down, not to the side", 0f, layer.x)
            assertEquals(0f, screens.x)
            assertTrue("the screens show round it", screens.scale > layer.scale && screens.scale < 1f)
            assertTrue(screens.scrim > 0f)

            rule.runOnIdle { rule.activity.onBackPressedDispatcher.dispatchOnBackCancelled() }
            rule.waitForIdle()
            assertTrue(back.isAtRest)
            assertEquals(1f, layer.scale)
        }
        assertEquals(0, closed)
    }

    @Test
    fun `however it comes and goes, the screens are set back by as much of them as it covers`() {
        left = 1f
        assertEquals("not there, it leaves them be", Still, screens)
        left = 0.5f
        val halfway = screens
        left = 0f
        assertTrue(screens.scale < halfway.scale && halfway.scale < 1f)
        assertTrue(screens.scrim > halfway.scrim && halfway.scrim > 0f)
        assertEquals(0f, screens.x)
    }

    @Test
    fun `let go, it leaves from where it was, and the screens fill the window as it does`() {
        pull()
        val pulled = layer
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertEquals(1, closed)
        assertFalse(back.isAtRest)
        assertEquals(pulled.scale, layer.scale)
        assertEquals(pulled.y, layer.y)

        left = 1f
        assertEquals(1f, screens.scale)
        assertEquals(0f, screens.x)
        assertEquals(0f, screens.scrim)
        back.reset()
        assertTrue(back.isAtRest)
    }

    @Test
    fun `the screens under it stay asleep while it is only pulled, and wake as it is gone back from`() {
        var isCovered by mutableStateOf(true)
        lateinit var lifecycle: Lifecycle
        under = {
            CoverableLayer(isCovered = isCovered, isHidden = { isCovered && back.isAtRest }, back = back) { lifecycle = LocalLifecycleOwner.current.lifecycle }
        }
        pull()
        assertEquals(Lifecycle.State.CREATED, lifecycle.currentState)
        rule.runOnIdle { isCovered = false }
        rule.waitForIdle()
        assertEquals(Lifecycle.State.RESUMED, lifecycle.currentState)
    }

    @Test
    fun `gone back from without a gesture, nothing is pulled`() {
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertEquals(1, closed)
        assertTrue(back.isAtRest)
    }
}
