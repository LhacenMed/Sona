package com.lhacenmed.sona.core.designsystem.component.fab

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.animateFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import com.lhacenmed.sona.core.designsystem.component.LaunchMiniPlayerRise
import com.lhacenmed.sona.core.designsystem.component.LaunchOrder
import com.lhacenmed.sona.core.designsystem.component.bottomSystemBarHeight
import com.lhacenmed.sona.core.designsystem.component.launchEntrance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.lhacenmed.sona.core.designsystem.R
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.LocalPlayerSheetHeight
import com.lhacenmed.sona.core.designsystem.component.PlayerSheetHeight
import com.lhacenmed.sona.core.designsystem.component.SonaPlayingIndicatorBox
import com.lhacenmed.sona.core.designsystem.component.WindowOverlay
import com.lhacenmed.sona.core.designsystem.component.screen.LocalScreenLists
import com.lhacenmed.sona.core.designsystem.component.screen.PlayingRow
import com.lhacenmed.sona.core.designsystem.component.screen.ScreenLists
import com.lhacenmed.sona.core.designsystem.component.screen.screenList
import com.lhacenmed.sona.core.designsystem.component.tooltip
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.ExpressiveMotion
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.designsystem.theme.pressedCornerRadius
import com.lhacenmed.sona.core.designsystem.theme.rememberPressFraction
import com.lhacenmed.sona.core.designsystem.theme.roundedShape
import kotlinx.coroutines.launch

/** How tall a screen's primary FAB is: Material's medium FAB - see [SonaFloatingActionButtonMenu]. */
internal val PrimaryButtonSize = 80.dp

/** How tall the scroll button is: Material's FAB. Its small FAB is deprecated in M3 Expressive. */
private val ScrollButtonSize = 56.dp

/**
 * The gap between two FABs in the stack, and between the stack and the player or navigation bar below it:
 * Material's FAB margin, the keyline every section of a screen keeps from the edge.
 */
internal val StackSpacing = SonaComponentStyle.ContentHorizontalPadding

/** The corners the scroll button rests with: Material's FAB corner. */
private val ScrollButtonCornerRadius = 16.dp

/**
 * A screen's own buttons, as [FloatingActionButtonStack] holds them - a [SonaFloatingActionButtonMenu] or
 * [SonaExtendedFloatingActionButtons]. [height] is how tall they stand, read where the stack draws them: 0
 * while the screen has turned them off, which the stack closes the gap under.
 */
internal sealed interface ScreenButtons {
    val height: Dp
}

/**
 * A screen's second button - see [SonaSecondaryFloatingActionButton]: as small as the scroll button and drawn as it is, right
 * above the screen's own, while [visible].
 */
internal class SecondaryButton(
    private val latest: State<SecondaryButtonContent>,
) {
    val content: SecondaryButtonContent get() = latest.value
}

internal class SecondaryButtonContent(val icon: ImageVector, val contentDescription: String, val visible: () -> Boolean, val onClick: () -> Unit)

/** Where the scroll button takes the screen's list: back to its top, or to the row playing in it. */
private sealed interface ScrollTarget {
    data object Top : ScrollTarget

    data class Playing(val row: PlayingRow) : ScrollTarget
}

/**
 * Everything a window's FABs are drawn from - see [FloatingActionButtonStack]. All of it is state, read
 * where it is drawn: what is drawn over the window is composed apart from the screen and the player, so
 * anything it only captured from them would stay as it was when first drawn.
 */
@Stable
internal class FloatingActionButtonStackState {
    /** The screen's lists, the stack following the one it shows most of - see [screenList]. */
    val screenLists = ScreenLists()

    /** The screen's own buttons, if it has any - see [ScreenButtons]. */
    var screenButtons: ScreenButtons? by mutableStateOf(null)

    /** The screen's second button, if it has one - see [SonaSecondaryFloatingActionButton]. */
    var secondaryButton: SecondaryButton? by mutableStateOf(null)

    /** The player the stack stands on - see [LocalPlayerSheetHeight]. */
    var playerSheet: PlayerSheetHeight by mutableStateOf(PlayerSheetHeight(current = { 0.dp }, collapsed = 0.dp))

    /** The navigation bar the stack stands on while there is no mini player. */
    var navigationBarHeight: Dp by mutableStateOf(0.dp)

    /** How high each of the screen's own bars at its foot reaches, from the window's bottom - see [floatingActionButtonFloor]. */
    internal val floors = mutableStateMapOf<Any, Dp>()

    /**
     * How much of the window's bottom stands covered at this moment: by the player, by the navigation bar while the player is
     * lower, or by the highest of the screen's own bars at its foot.
     */
    val coveredHeight: Dp
        get() = max(max(playerSheet.value, navigationBarHeight), floors.values.maxOrNull() ?: 0.dp)

    /**
     * How high the stack's bottom stands above the window's bottom at this moment: a FAB's margin above
     * [coveredHeight]. Read where the stack is laid out, so following the player recomposes nothing.
     */
    val standingHeight: Dp
        get() = coveredHeight + StackSpacing

    /**
     * The room a list keeps at its end for the stack - see [FloatingActionButtonStack]: a screen's extended buttons -
     * its Save, its Add - with a FAB's margin over them, since what they do has to stay in reach at the list's end. Every
     * other button steps aside there instead, and keeps no room.
     */
    val reservedHeight: Dp
        get() = (screenButtons as? ExtendedButtons)?.height?.takeIf { it > 0.dp }?.let { it + StackSpacing } ?: 0.dp

    /**
     * Whether the screen's list has come to its end with its last row under the buttons that step aside - the scroll
     * button, the second one and a menu FAB - however it got there: scrolled down to it, or too short to scroll at all.
     * Told by where the list's end lies alone, never by which way it last moved, so it cannot flicker while scrolling.
     */
    fun coversListEnd(windowHeightPx: Float, density: Density): Boolean {
        val endPx = screenLists.current?.endInWindowPx ?: return false
        val lowestButton = (screenButtons as? PrimaryButton)?.height?.takeIf { it > 0.dp } ?: ScrollButtonSize
        return endPx > windowHeightPx - with(density) { (standingHeight + reservedHeight + lowestButton).toPx() }
    }
}

internal val LocalFloatingActionButtonStack = staticCompositionLocalOf<FloatingActionButtonStackState?> { null }

/**
 * Marks this as a bar of the screen's own at its foot - its Copy and Share, its Save - which the window's FABs stand above, a
 * FAB's margin over its top, as they stand above the mini player: the scroll button never lands on it. Where it reaches is
 * read as it is laid out, so a bar that grows, shrinks or leaves moves the stack with it; nothing of the bar itself changes.
 */
fun Modifier.floatingActionButtonFloor(): Modifier = composed {
    val stack = LocalFloatingActionButtonStack.current ?: return@composed this
    val density = LocalDensity.current
    val key = remember { Any() }
    DisposableEffect(stack, key) { onDispose { stack.floors.remove(key) } }
    onGloballyPositioned { coordinates ->
        val windowHeight = coordinates.findRootCoordinates().size.height
        val reach = with(density) { (windowHeight - coordinates.boundsInWindow().top).coerceAtLeast(0f).toDp() }
        if (stack.floors[key] != reach) stack.floors[key] = reach
    }
}

/**
 * Every FAB the screen [content] shows, stacked at the window's bottom end: the screen's own buttons, if it
 * has any - see [ScreenButtons] - and above them a scroll button for the list the screen shows - see
 * [screenList].
 *
 * They are drawn on the [WindowOverlay], over the player, on the content keyline, and move on Material's
 * expressive springs - see [ExpressiveMotion]. Every screen is wrapped in one, inside the
 * player, so every screen - and every list - has them.
 *
 * The stack stands on the player - see [LocalPlayerSheetHeight] - a FAB's margin above its top, or above
 * the navigation bar while there is no mini player, and follows it frame by frame: it rides up as the
 * mini player slides in and back down as it slides away, and rides the player's top as it is dragged up.
 *
 * A list keeps room at its end only for a screen's extended buttons - [LocalBottomContentPadding] is given to
 * [content] with [FloatingActionButtonStackState.reservedHeight] added, with nothing asked of the screen - since a Save
 * or an Add has to stay in reach. Every other button steps aside instead once the list's end lies under it - see
 * [FloatingActionButtonStackState.coversListEnd] - whether scrolled down to or too short to scroll, and is back as soon
 * as the end is clear of it: no list keeps room for buttons that are not there. The whole stack steps aside together
 * while the player is raised over the screen, and while the list is fast scrolled. None of this moves the list - the
 * room kept depends only on which buttons the screen has - while a screen whose own FAB is turned off or hidden, as the
 * library's is while searched, has none, and the way back to the top glides down into its place.
 *
 * The scroll button takes the list back to its top once it is a quarter of a screen from it. Nearer the top,
 * it takes the list to the row it marks as playing instead, while that row is off screen - see
 * [com.lhacenmed.sona.core.designsystem.component.screen.PlayingRow] - showing the playing bars that row's
 * cover shows. It steps aside while the screen's own FAB has its menu open. Where it goes is told by how
 * the list has scrolled alone - see [ScreenList] - so nothing around the list changes when it shows.
 */
@Composable
fun FloatingActionButtonStack(content: @Composable () -> Unit) {
    val stack = remember { FloatingActionButtonStackState() }
    // Handed over as they are composed: the window overlay is composed above the player that provides them.
    stack.playerSheet = LocalPlayerSheetHeight.current
    stack.navigationBarHeight = bottomSystemBarHeight
    CompositionLocalProvider(
        LocalFloatingActionButtonStack provides stack,
        LocalScreenLists provides stack.screenLists,
        LocalBottomContentPadding provides LocalBottomContentPadding.current + stack.reservedHeight,
        content = content,
    )
    // Arriving with the mini player as the app opens, the last of the library to come - see LaunchEntrance.
    WindowOverlay {
        Box(modifier = Modifier.fillMaxSize().launchEntrance(LaunchOrder.MINI_PLAYER, rise = LaunchMiniPlayerRise)) {
            FloatingActionButtons(stack)
        }
    }
}

/** What [FloatingActionButtonStack] draws over the window - everything read from [stack]'s state. */
@Composable
private fun BoxScope.FloatingActionButtons(stack: FloatingActionButtonStackState) {
    ExpressiveMotion {
        val screenButtons = stack.screenButtons
        // Read here, in the stack's own composition, so a change to them is drawn in the frame it happens in.
        val screenButtonsHeight = screenButtons?.height ?: 0.dp
        val secondaryLift = if (screenButtonsHeight > 0.dp) screenButtonsHeight + StackSpacing else 0.dp
        val secondary = stack.secondaryButton?.content
        val isSecondaryVisible = secondary?.visible?.invoke() == true
        val scrollButtonLift = secondaryLift + if (isSecondaryVisible) ScrollButtonSize + StackSpacing else 0.dp
        // Glides between the places rather than jumping, as the buttons beneath it grow in or shrink away.
        val shownSecondaryLift = animateDpAsState(
            targetValue = secondaryLift,
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            label = "secondaryButtonLift",
        )
        val shownScrollButtonLift = animateDpAsState(
            targetValue = scrollButtonLift,
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            label = "scrollButtonLift",
        )
        val density = LocalDensity.current
        val windowHeightPx = LocalWindowInfo.current.containerSize.height.toFloat()
        // Out of the way while the player is raised over the screen and while its list is fast scrolled - the screen's
        // extended buttons too - and, but for them, while the list's end lies under the stack.
        val isClearState = remember(stack) {
            derivedStateOf {
                !stack.playerSheet.isRaised && stack.screenLists.current?.isFastScrolling?.invoke() != true
            }
        }
        val isShownState = remember(stack, isClearState, density, windowHeightPx) {
            derivedStateOf { isClearState.value && !stack.coversListEnd(windowHeightPx, density) }
        }
        val scrollTarget by remember(stack, isShownState, density, windowHeightPx) {
            derivedStateOf {
                val list = stack.screenLists.current
                when {
                    list == null || !isShownState.value || (stack.screenButtons as? PrimaryButton)?.expanded == true -> null
                    list.isAwayFromTop -> ScrollTarget.Top
                    else -> {
                        val uncoveredBottomPx = windowHeightPx - with(density) { stack.coveredHeight.toPx() }
                        list.playingRow()?.takeUnless { list.showsRow(it.index, uncoveredBottomPx) }?.let(ScrollTarget::Playing)
                    }
                }
            }
        }
        val isShown by isShownState
        val anchor = Modifier
            .align(Alignment.BottomEnd)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .offset { IntOffset(0, -stack.standingHeight.roundToPx()) }
            .padding(end = SonaComponentStyle.ContentHorizontalPadding)
        val scope = rememberCoroutineScope()

        ScrollButton(
            target = scrollTarget,
            onClick = { target ->
                stack.screenLists.current?.let { list ->
                    scope.launch {
                        when (target) {
                            ScrollTarget.Top -> list.scrollToTop()
                            is ScrollTarget.Playing -> list.scrollToRow(target.row.index)
                        }
                    }
                }
            },
            modifier = anchor.offset { IntOffset(0, -shownScrollButtonLift.value.roundToPx()) },
        )
        if (secondary != null) {
            SecondaryButtonFab(
                content = secondary,
                // Out of the way as the scroll button is: while the stack steps aside, and while the screen's own menu is open.
                visible = isSecondaryVisible && isShown && (screenButtons as? PrimaryButton)?.expanded != true,
                modifier = anchor.offset { IntOffset(0, -shownSecondaryLift.value.roundToPx()) },
            )
        }
        when (screenButtons) {
            is PrimaryButton -> screenButtons.content?.let { content ->
                PrimaryButtonMenu(button = screenButtons, content = content, isShown = isShown, anchor = anchor, standingHeight = { stack.standingHeight })
            }
            is ExtendedButtons -> ExtendedButtonColumn(buttons = screenButtons.buttons, isShown = isClearState.value, anchor = anchor)
            null -> Unit
        }
    }
}

/** A screen's second button: Material's FAB, as the scroll button is - see [SonaSecondaryFloatingActionButton]. */
@Composable
private fun SecondaryButtonFab(content: SecondaryButtonContent, visible: Boolean, modifier: Modifier) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressFraction by rememberPressFraction(interactionSource)
    FloatingActionButton(
        onClick = content.onClick,
        modifier = modifier.animateFloatingActionButton(visible = visible, alignment = Alignment.Center).tooltip(content.contentDescription),
        shape = roundedShape(pressedCornerRadius(pressFraction, restingRadius = ScrollButtonCornerRadius)),
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        interactionSource = interactionSource,
    ) {
        Icon(imageVector = content.icon, contentDescription = content.contentDescription)
    }
}

/**
 * A screen's second button - the way to a screen of its own, beside the screen's own FAB: as small as the scroll button and
 * drawn as it is, standing right above the screen's own FAB, the scroll button rising above it, while [visible] - read where it
 * is drawn, as the stack reads everything. Called once from a screen within a [FloatingActionButtonStack].
 */
@Composable
fun SonaSecondaryFloatingActionButton(icon: ImageVector, contentDescription: String, visible: () -> Boolean, onClick: () -> Unit) {
    val stack = checkNotNull(LocalFloatingActionButtonStack.current) { "A FAB needs a FloatingActionButtonStack" }
    val latest = rememberUpdatedState(SecondaryButtonContent(icon, contentDescription, visible, onClick))
    val button = remember { SecondaryButton(latest) }
    DisposableEffect(stack, button) {
        stack.secondaryButton = button
        onDispose { if (stack.secondaryButton === button) stack.secondaryButton = null }
    }
}

/** What the scroll button last pointed to, kept while it hides - so its icon never changes on its way out. */
private class LastScrollTarget {
    var value: ScrollTarget = ScrollTarget.Top
}

/**
 * The scroll button: Material's FAB, pressing as every press in Sona does - shown while it has a [target],
 * an arrow while that is the list's top and the playing bars while it is the playing row, crossfading as it
 * turns from one to the other.
 */
@Composable
private fun ScrollButton(target: ScrollTarget?, onClick: (ScrollTarget) -> Unit, modifier: Modifier) {
    val lastTarget = remember { LastScrollTarget() }
    val shownTarget = target ?: lastTarget.value
    if (target != null) SideEffect { lastTarget.value = target }
    val scrollToPlayingLabel = stringResource(R.string.fab_scroll_to_playing)
    val scrollToTopLabel = stringResource(R.string.fab_scroll_to_top)
    val interactionSource = remember { MutableInteractionSource() }
    val pressFraction by rememberPressFraction(interactionSource)
    FloatingActionButton(
        onClick = { target?.let(onClick) },
        modifier = modifier.animateFloatingActionButton(visible = target != null, alignment = Alignment.Center)
            .tooltip(if (shownTarget is ScrollTarget.Playing) scrollToPlayingLabel else scrollToTopLabel),
        shape = roundedShape(pressedCornerRadius(pressFraction, restingRadius = ScrollButtonCornerRadius)),
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        interactionSource = interactionSource,
    ) {
        AnimatedContent(
            targetState = shownTarget,
            contentKey = { it is ScrollTarget.Playing },
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "scrollButtonIcon",
        ) { icon ->
            if (icon is ScrollTarget.Playing) {
                SonaPlayingIndicatorBox(
                    isActive = true,
                    isPlaying = target != null && icon.row.isPlaying,
                    color = LocalContentColor.current,
                    modifier = Modifier.semantics { contentDescription = scrollToPlayingLabel },
                )
            } else {
                Icon(imageVector = SonaIcons.KeyboardArrowUp, contentDescription = scrollToTopLabel)
            }
        }
    }
}
