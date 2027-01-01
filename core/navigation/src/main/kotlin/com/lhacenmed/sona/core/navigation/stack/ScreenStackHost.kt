package com.lhacenmed.sona.core.navigation.stack

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import com.lhacenmed.sona.core.designsystem.component.WindowOverlays
import com.lhacenmed.sona.core.navigation.AppNavigator
import com.lhacenmed.sona.core.navigation.LocalNavigator
import kotlinx.coroutines.launch

/**
 * Shows the screens open in [stack], over the window's own first place, [home] - and over them all the one [player], where the
 * window has one: screens open, close and are pulled aside beneath it, and it stays where it is; as [playerOpen], 0 to 1, says it
 * covers them, they are [setBack]. What a screen lays over the
 * window - its buttons, their menu, a scrim - moves with the screen, over the player. [modifier] is on the screens alone.
 *
 * Navigation 3 keeps each one's saved state and view models, for as long as it is open; one [Stage] draws them, live, through
 * every move: opening, going back, and the system's back gesture, during which the screen shrinks and follows the finger over
 * the one below, as Android's own preview does. Behind them all is [backdrop] - see-through where the window lies over another
 * app.
 */
@Composable
fun ScreenStackHost(
    stack: ScreenStack,
    modifier: Modifier = Modifier,
    backdrop: Color = MaterialTheme.colorScheme.background,
    player: (@Composable () -> Unit)? = null,
    playerOpen: () -> Float = { 0f },
    home: @Composable () -> Unit,
) {
    ScreenStackHost(stack, backdrop, modifier, player, playerOpen) { open ->
        if (open.screen == null) home() else ScreenFrame(open.screen, open.arrivesAtPlaying, hasPlayer = player != null && open.screen.hasPlayer)
    }
}

@Composable
internal fun ScreenStackHost(
    stack: ScreenStack,
    backdrop: Color,
    modifier: Modifier = Modifier,
    player: (@Composable () -> Unit)? = null,
    playerOpen: () -> Float = { 0f },
    content: @Composable (OpenScreen) -> Unit,
) {
    val entries = rememberDecoratedNavEntries(
        stack.screens,
        listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()),
    ) { open ->
        NavEntry(open, contentKey = open.id) {
            if (open.screen?.isPrivate == true) {
                DisposableEffect(stack) {
                    stack.drawnPrivateScreens++
                    onDispose { stack.drawnPrivateScreens-- }
                }
            }
            CompositionLocalProvider(LocalNavigator provides rememberStackNavigator(stack, open.id)) { content(open) }
        }
    }
    val stage = remember { Stage() }
    stage.sync(entries, isArrival = stack.top.isArrival)
    val motion = MaterialTheme.motionScheme
    val focusManager = LocalFocusManager.current
    // Composed ahead of the screens, whose own handlers - a selection, an open player, a search - answer a back first.
    BackGestureHandler(
        stage.back,
        isEnabled = stack.isCovered,
        canGoBack = { stack.isCovered },
        onHold = stage::onHold,
        onBack = {
            stage.commit()
            focusManager.clearFocus()
            stack.back()
        },
    )
    LaunchedEffect(stage.move) {
        val move = stage.move ?: return@LaunchedEffect
        if (move.kind == MoveKind.COMMIT) {
            move.slide.animateTo(1f, tween(SETTLE_MILLIS, easing = StandardEasing))
        } else {
            launch { move.fade.animateTo(1f, motion.fastEffectsSpec()) }
            move.slide.animateTo(1f, motion.fastSpatialSpec())
        }
        stage.done(move)
    }
    val top = entries.last().contentKey
    val below = entries.getOrNull(entries.size - 2)?.contentKey
    val drawn = stage.drawn(entries)
    val frames = drawn.associate { it.contentKey to stage.paint(it.contentKey) }
    val overlays = remember { mutableMapOf<Any, WindowOverlays>() }
    overlays.keys.retainAll(drawn.mapTo(HashSet()) { it.contentKey })
    Box(Modifier.fillMaxSize().background(backdrop)) {
        PageBox(backdrop, corner = { stage.back.corner }, paint = { _, _ -> setBack(covered = playerOpen()) }) {
            Box(modifier.fillMaxSize().background(backdrop)) {
                for (entry in drawn) key(entry.contentKey) {
                    Page(
                        stage = stage,
                        backdrop = backdrop,
                        frame = frames[entry.contentKey],
                        isTop = entry.contentKey == top,
                        isBelow = entry.contentKey == below,
                        overlays = overlays.getOrPut(entry.contentKey) { WindowOverlays() },
                    ) { entry.Content() }
                }
            }
        }
        player?.invoke()
        for (entry in drawn) key(entry.contentKey) {
            PageOverlays(stage, entry.contentKey, frames[entry.contentKey], overlays.getValue(entry.contentKey))
        }
    }
}

/**
 * What stands over every screen goes on from the one on top: a prompt, the player - or the video, which [from] names as it
 * opens a screen it is to open out again after.
 */
@Composable
fun rememberTopNavigator(stack: ScreenStack, from: () -> Layer? = { null }): AppNavigator = rememberStackNavigator(stack, id = null, from)

/** Has [layer] do as a change of screen asks: open out over the screens, or step aside for the one come to. */
@Composable
fun LayerCallEffect(stack: ScreenStack, layer: Layer, onOpen: () -> Unit, onStepAside: () -> Unit) {
    val call = stack.layerCall
    LaunchedEffect(call) {
        if (call == null || !call.answer(layer)) return@LaunchedEffect
        if (call.opened == layer) onOpen() else onStepAside()
    }
}

@Composable
private fun rememberStackNavigator(stack: ScreenStack, id: Int?, from: () -> Layer? = { null }): AppNavigator {
    val focusManager = LocalFocusManager.current
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val latestFrom = rememberUpdatedState(from)
    return remember(stack, id, focusManager, backDispatcher) {
        // A field left keeps no keyboard up over the screen gone to.
        StackNavigator(stack, id, from = { latestFrom.value() }, onLeave = { focusManager.clearFocus() }, pressBack = { backDispatcher?.onBackPressed() })
    }
}
