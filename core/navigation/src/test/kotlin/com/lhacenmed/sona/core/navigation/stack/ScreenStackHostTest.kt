package com.lhacenmed.sona.core.navigation.stack

import android.os.Build
import android.view.View
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lhacenmed.sona.core.designsystem.component.screen.HideWithScreen
import com.lhacenmed.sona.core.navigation.AppNavigator
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private data class Named(val name: String, override val isPrivate: Boolean = false) : Screen {
    @Composable
    override fun Content() = Unit
}

/** A screen's view model, made with a saved state as Hilt makes every one of the app's, and telling when it goes. */
private class Watched(@Suppress("unused") val saved: SavedStateHandle) : ViewModel() {
    override fun onCleared() {
        cleared++
    }

    companion object {
        var cleared = 0
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
class ScreenStackHostTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val stack = ScreenStack(SavedStateHandle())
    private val navigators = mutableMapOf<String, AppNavigator>()
    private val lifecycles = mutableMapOf<String, Lifecycle>()
    private val disposed = mutableListOf<String>()
    private var handled = 0
    private var handlesBack by mutableStateOf(setOf<String>())
    private var dialogView: View? = null
    private var dialogOn by mutableStateOf<String?>(null)

    private fun show() = rule.setContent {
        ScreenStackHost(stack, backdrop = Color.White) { open ->
            val name = (open.screen as Named?)?.name ?: "home"
            navigators[name] = LocalNavigator.current
            lifecycles[name] = LocalLifecycleOwner.current.lifecycle
            viewModel { Watched(createSavedStateHandle()) }
            BackHandler(enabled = name in handlesBack) { handled++ }
            DisposableEffect(Unit) { onDispose { disposed += name } }
            var count by rememberSaveable { mutableIntStateOf(0) }
            var kept by remember { mutableIntStateOf(0) }
            Button(onClick = { count++; kept++ }) { Text("$name $count $kept") }
            if (dialogOn == name) Dialog(onDismissRequest = {}) {
                HideWithScreen()
                dialogView = LocalView.current
                Text("dialog of $name")
            }
        }
    }

    private fun go(from: String, screen: Screen) {
        rule.runOnIdle { navigators.getValue(from).go(screen) }
        rule.waitForIdle()
    }

    private fun pressBack() {
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun gesture(progress: Float) = BackEventCompat(touchX = 100f, touchY = 300f, progress = progress, swipeEdge = BackEventCompat.EDGE_LEFT)

    @Test
    fun `a screen come back to is as it was left, and one gone back from is gone with its view model`() {
        Watched.cleared = 0
        show()
        rule.onNodeWithText("home 0 0").performClick()
        go("home", Named("a"))
        rule.onNodeWithText("a 0 0").performClick()
        go("a", Named("b"))
        rule.onNodeWithText("a 1 1").assertIsNotDisplayed()
        rule.onNodeWithText("b 0 0").assertIsDisplayed()

        pressBack()
        rule.onNodeWithText("a 1 1").assertIsDisplayed()
        assertEquals(listOf("b"), disposed)
        assertEquals(1, Watched.cleared)

        pressBack()
        rule.onNodeWithText("home 1 1").assertIsDisplayed()
        assertFalse(stack.isCovered)
    }

    @Test
    fun `only the screen on top lives, hears back and opens another`() {
        handlesBack = setOf("home", "a")
        show()
        go("home", Named("a"))
        go("a", Named("b"))
        assertEquals(Lifecycle.State.CREATED, lifecycles.getValue("home").currentState)
        assertEquals(Lifecycle.State.CREATED, lifecycles.getValue("a").currentState)
        assertEquals(Lifecycle.State.RESUMED, lifecycles.getValue("b").currentState)

        go("a", Named("c"))
        rule.onNodeWithText("b 0 0").assertIsDisplayed()

        pressBack()
        assertEquals(0, handled)
        assertEquals(Lifecycle.State.RESUMED, lifecycles.getValue("a").currentState)
        pressBack()
        assertEquals(1, handled)
        rule.onNodeWithText("a 0 0").assertIsDisplayed()
    }

    @Test
    fun `a back gesture shows the screen below, and lets go either way`() {
        show()
        go("home", Named("a"))
        val back = rule.activity.onBackPressedDispatcher
        rule.runOnIdle {
            back.dispatchOnBackStarted(gesture(0f))
            back.dispatchOnBackProgressed(gesture(0.5f))
        }
        rule.waitForIdle()
        rule.onNodeWithText("home 0 0").assertIsDisplayed()
        assertEquals(Lifecycle.State.STARTED, lifecycles.getValue("home").currentState)

        rule.runOnIdle { back.dispatchOnBackCancelled() }
        rule.waitForIdle()
        rule.onNodeWithText("home 0 0").assertIsNotDisplayed()
        rule.onNodeWithText("a 0 0").assertIsDisplayed()

        rule.runOnIdle {
            back.dispatchOnBackStarted(gesture(0f))
            back.dispatchOnBackProgressed(gesture(0.9f))
            back.onBackPressed()
        }
        rule.waitForIdle()
        rule.onNodeWithText("home 0 0").assertIsDisplayed()
        assertEquals(listOf("a"), disposed)
    }

    @Test
    fun `a screen closed from under another leaves the one on top as it is`() {
        show()
        go("home", Named("a"))
        rule.runOnIdle {
            navigators.getValue("a").go(Named("b"))
            navigators.getValue("a").close()
        }
        rule.waitForIdle()
        rule.onNodeWithText("b 0 0").performClick()
        go("b", Named("c"))
        rule.runOnIdle { navigators.getValue("b").close() }
        rule.waitForIdle()
        rule.onNodeWithText("c 0 0").assertIsDisplayed()
        pressBack()
        rule.onNodeWithText("home 0 0").assertIsDisplayed()
    }

    @Test
    fun `a dialog hides with its screen, and shows again with it`() {
        show()
        go("home", Named("a"))
        rule.runOnIdle { dialogOn = "a" }
        rule.runOnIdle { assertTrue(checkNotNull(dialogView).isShown) }
        go("a", Named("b"))
        rule.runOnIdle { assertFalse(checkNotNull(dialogView).isShown) }
        pressBack()
        rule.runOnIdle { assertTrue(checkNotNull(dialogView).isShown) }
    }

    @Test
    fun `the window is private while a private screen is open or on its way out`() {
        show()
        go("home", Named("folder", isPrivate = true))
        assertTrue(stack.isPrivate)
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.mainClock.advanceTimeByFrame()
        assertFalse(stack.isCovered)
        assertTrue(stack.isPrivate)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertFalse(stack.isPrivate)
    }

    @Test
    fun `an arrival is over the first place alone, and there at once`() {
        show()
        go("home", Named("a"))
        rule.mainClock.autoAdvance = false
        rule.runOnIdle { stack.arriveAt(Named("updates")) }
        rule.waitForIdle()
        repeat(2) { rule.mainClock.advanceTimeByFrame() }
        rule.waitForIdle()
        rule.onNodeWithText("updates 0 0").assertIsDisplayed()
        rule.onNodeWithText("home 0 0").assertIsNotDisplayed()
        assertEquals(listOf(null, Named("updates")), stack.screens.map { it.screen })
    }

    @Test
    fun `the screens open come back with the saved state`() {
        val saved = SavedStateHandle()
        ScreenStack(saved).apply {
            open(Named("a"))
            open(Named("b"))
        }
        @Suppress("RestrictedApi")
        val restored = ScreenStack(SavedStateHandle.createHandle(saved.savedStateProvider().saveState(), null))
        assertEquals(listOf(null, Named("a"), Named("b")), restored.screens.map { it.screen })
    }

    @Test
    fun `a stack first asked for where state may only be read is made all the same`() {
        val snapshot = Snapshot.takeSnapshot()
        val made = snapshot.enter { ScreenStack(SavedStateHandle()).also { assertFalse(it.isCovered) } }
        snapshot.dispose()
        made.open(Named("a"))
        assertTrue(made.isCovered)
    }

    @Test
    fun `a screen opened from the player has it step aside, and open out again only as that very screen closes`() {
        val asked = mutableListOf<String>()
        lateinit var player: AppNavigator
        rule.setContent {
            LayerCallEffect(stack, Layer.VIDEO, onOpen = { asked += "open" }, onStepAside = { asked += "aside" })
            player = rememberTopNavigator(stack, from = { Layer.VIDEO })
            ScreenStackHost(stack, backdrop = Color.White, player = { Text("player") }) { open ->
                val name = (open.screen as Named?)?.name ?: "home"
                navigators[name] = LocalNavigator.current
                Text(name)
            }
        }
        rule.runOnIdle { player.go(Named("a")) }
        rule.waitForIdle()
        go("a", Named("b"))
        // One player over them all, whichever is on top.
        rule.onNodeWithText("player").assertIsDisplayed()
        pressBack()
        assertEquals(listOf("aside", "aside"), asked)
        pressBack()
        assertEquals(listOf("aside", "aside", "open"), asked)
    }

    @Test
    fun `all of it stops under what covers it, and lives again once uncovered`() {
        var isCovered by mutableStateOf(false)
        handlesBack = setOf("home")
        lateinit var lifecycle: Lifecycle
        rule.setContent {
            CoverableLayer(isCovered = isCovered, isHidden = { isCovered }, back = remember { LayerBack(left = { 0f }) }) {
                lifecycle = LocalLifecycleOwner.current.lifecycle
                BackHandler { handled++ }
                Text("beneath")
            }
        }
        rule.onNodeWithText("beneath").assertIsDisplayed()
        rule.runOnIdle { isCovered = true }
        rule.onNodeWithText("beneath").assertIsNotDisplayed()
        assertEquals(Lifecycle.State.CREATED, lifecycle.currentState)
        rule.runOnIdle { isCovered = false }
        rule.onNodeWithText("beneath").assertIsDisplayed()
        assertEquals(Lifecycle.State.RESUMED, lifecycle.currentState)
        pressBack()
        assertEquals(1, handled)
    }
}
