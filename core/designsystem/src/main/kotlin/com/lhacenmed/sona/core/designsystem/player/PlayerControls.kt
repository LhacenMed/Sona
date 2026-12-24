@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.lhacenmed.sona.core.designsystem.player

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonGroupScope
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.IconToggleButtonColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lhacenmed.sona.core.designsystem.component.SonaIconButtonGroup
import com.lhacenmed.sona.core.designsystem.component.tooltip
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.designsystem.theme.ContainerEdge
import com.lhacenmed.sona.core.designsystem.theme.iconButtonPressShapes
import com.lhacenmed.sona.core.designsystem.theme.iconTogglePressShapes
import com.lhacenmed.sona.core.designsystem.theme.togglePressShapes
import com.lhacenmed.sona.core.model.RepeatCount
import com.lhacenmed.sona.core.model.RepeatMode
import kotlin.math.floor

/**
 * The measures every player's controls are built from - the music player's, its lyrics sheet's and the video player's -
 * so the players read as one design, and retuning one value here retunes them all.
 *
 * A row of controls stands its buttons' own bounds on the player's keyline - what a press, or a control that is on,
 * shows - rather than their glyphs. The top bar and the title's row stand their glyphs on it - see [BarGlyphInset].
 */
object PlayerControls {
    /** How far in from the sides a player stands its content - the artwork, the title, the seek bar and its times. */
    val Keyline = 24.dp

    /** The seek bar's line and its upright thumb - the music player's and the video player's alike. */
    val SeekTrackHeight = 4.dp
    val SeekThumbSize = DpSize(4.dp, 20.dp)

    /** A control of a player's bars: its touch target, and the glyph within it. */
    val BarButtonSize = 44.dp
    val BarIconSize = 22.dp

    /** How far a bar button's glyph stands in from its edge - what a row ending in one leaves off its keyline, so the glyph is on it. */
    val BarGlyphInset = (BarButtonSize - BarIconSize) / 2

    /** The transport: previous and next either side of play, [TransportGap] apart where the room allows. */
    val SkipButtonSize = 56.dp
    val SkipIconSize = 28.dp
    val PlayButtonSize = 72.dp
    val PlayIconSize = 32.dp
    val TransportGap = 32.dp

    /** How quiet a player's secondary text is - an artist, a header's second line, the time at the seek bar's end. */
    const val SECONDARY_ALPHA = 0.72f

    /**
     * The transport's gap across [width]: its controls - with [hasCorners], shuffle and repeat at its ends too - as far
     * apart as the room allows, up to [TransportGap]. Worked out in whole pixels of [density], as the row is laid out: a
     * single one too many, and the group would fold its last button away into a menu.
     */
    fun transportGap(width: Dp, hasCorners: Boolean, density: Density): Dp = with(density) {
        val corners = if (hasCorners) BarButtonSize.roundToPx() * 2 else 0
        val gaps = if (hasCorners) 4 else 2
        val room = floor(width.toPx()).toInt() - corners - SkipButtonSize.roundToPx() * 2 - PlayButtonSize.roundToPx()
        (room / gaps).toDp().coerceIn(0.dp, TransportGap)
    }
}

/** The repeat control's glyph for [this] mode - every player's. */
fun RepeatMode.transportIcon(): ImageVector =
    when (this) {
        RepeatMode.OFF, RepeatMode.ALL -> SonaIcons.Repeat
        RepeatMode.ONE -> SonaIcons.RepeatOne
        RepeatMode.STOP_AFTER_CURRENT -> SonaIcons.RepeatStop
    }

/** Whether the repeat button is drawn on: a mode that repeats, or a count under way. */
fun RepeatMode.isOn(count: RepeatCount?): Boolean = this != RepeatMode.OFF || count != null

/**
 * A player toggle's glyph: [icon] - or, while it counts something down, [count] written in its place - at most
 * [RepeatCount.MAX_TIMES]'s digits, as large as the icon's
 * room lets its digits be: the song repeated a count of times, how many more. In ASCII digits, as every count the player shows.
 */
@Composable
fun CountGlyph(icon: ImageVector, count: Int, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    if (count <= 0) return Icon(icon, contentDescription = contentDescription, tint = tint, modifier = modifier)
    val text = count.toString()
    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        // One or two digits as tall as the glyph they stand for; three a little smaller, so they keep within its width.
        val fontSize = with(LocalDensity.current) { (maxHeight * if (text.length <= 2) 0.8f else 0.6f).toSp() }
        Text(
            text = text,
            color = tint,
            fontSize = fontSize,
            lineHeight = fontSize,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.clearAndSetSemantics { contentDescription?.let { this.contentDescription = "$it, $text" } },
        )
    }
}

/**
 * What stands out in a player, the music player's and the video player's alike - the one place it is chosen: the play button and
 * the seek bar in [button], with [onButton] on it, and a control that is on in [checked]. The theme's secondary tones - the
 * playing cover's, where the theme follows it.
 */
@Immutable
class PlayerAccentColors(val button: Color, val onButton: Color, val checked: PlayerCheckedColors)

/** [PlayerAccentColors] in this scheme's tones. */
fun ColorScheme.playerAccentColors(): PlayerAccentColors = PlayerAccentColors(
    button = secondary,
    onButton = onSecondary,
    checked = PlayerCheckedColors(container = secondaryContainer, content = onSecondaryContainer),
)

/**
 * What a player's control that is on is drawn in - shuffle, repeat, the lyrics open, play while paused: its container,
 * squared - see [iconTogglePressShapes] - and its glyph. Each player provides its own once, through
 * [LocalPlayerCheckedColors], for every control within it.
 */
@Immutable
class PlayerCheckedColors(val container: Color, val content: Color)

val LocalPlayerCheckedColors = staticCompositionLocalOf<PlayerCheckedColors> { error("No player provides its checked colours") }

/**
 * A control standing alone in a player's bar - the way back, the lock: Material's icon button, pressing as every press in
 * the app does, its glyph [PlayerControls.BarIconSize] within a [PlayerControls.BarButtonSize] target, in [color]. With
 * [checked], it is a toggle - drawn in [LocalPlayerCheckedColors], squared, while on.
 */
@Composable
fun PlayerBarButton(
    icon: ImageVector,
    contentDescription: String?,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    checked: Boolean? = null,
) {
    PlayerIconButton(
        checked = checked,
        onClick = onClick,
        color = color,
        enabled = enabled,
        modifier = modifier.size(PlayerControls.BarButtonSize).tooltip(contentDescription),
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription, modifier = Modifier.size(PlayerControls.BarIconSize))
    }
}

/**
 * Controls standing together in a player's bar - a held one widening at its neighbours' expense, Material 3 Expressive's
 * button group, see [SonaIconButtonGroup]. Each is its own touch target, [spacing] apart, so one that is on stands clear
 * of the next.
 */
@Composable
fun PlayerButtonGroup(modifier: Modifier = Modifier, spacing: Dp = SonaComponentStyle.ItemSpacing, content: ButtonGroupScope.() -> Unit) {
    SonaIconButtonGroup(modifier = modifier, spacing = spacing, content = content)
}

/**
 * A control in a [PlayerButtonGroup]: [icon] in [color], [checked] as [PlayerBarButton] is. [onClick] is null for a
 * control that cannot act right now. [modifier] is applied beneath the group's width animation; [edge] is the side of
 * its container it stands against, if any - see [ContainerEdge]. [hasHold]: held, it does
 * something of its own, given in [modifier], rather than saying its name. [glyph] draws the icon, for one that moves.
 */
fun ButtonGroupScope.playerButton(
    icon: ImageVector,
    label: String,
    color: Color,
    onClick: (() -> Unit)?,
    checked: Boolean? = null,
    size: Dp = PlayerControls.BarButtonSize,
    iconSize: Dp = PlayerControls.BarIconSize,
    containerColor: Color = Color.Transparent,
    edge: ContainerEdge? = null,
    modifier: Modifier = Modifier,
    hasHold: Boolean = false,
    glyph: @Composable (Modifier) -> Unit = { Icon(imageVector = icon, contentDescription = label, modifier = it) },
) = customItem(
    buttonGroupContent = {
        val interactionSource = remember { MutableInteractionSource() }
        PlayerIconButton(
            checked = checked,
            onClick = { onClick?.invoke() },
            color = color,
            enabled = onClick != null,
            containerColor = containerColor,
            edge = edge,
            interactionSource = interactionSource,
            // The group's width comes first, and this gives way to it: all a press has to grow into.
            modifier = Modifier.animateWidth(interactionSource).then(modifier).size(size).tooltip(label.takeUnless { hasHold }),
        ) {
            glyph(Modifier.size(iconSize))
        }
    },
    menuContent = { menuState -> PlayerMenuItem(label, onClick, menuState::dismiss) },
)

/**
 * A control in a [PlayerButtonGroup] saying [text] for an icon - the speed, a sleep timer's time left - as wide as it
 * takes, and never narrower than any other control; [checked] as [PlayerBarButton] is.
 */
fun ButtonGroupScope.playerTextButton(text: String, label: String, color: Color, checked: Boolean = false, onClick: () -> Unit) =
    customItem(
        buttonGroupContent = {
            val interactionSource = remember { MutableInteractionSource() }
            val checkedColors = LocalPlayerCheckedColors.current
            ToggleButton(
                checked = checked,
                onCheckedChange = { onClick() },
                shapes = togglePressShapes(),
                colors = ToggleButtonColors(
                    containerColor = Color.Transparent,
                    contentColor = color,
                    disabledContainerColor = Color.Transparent,
                    disabledContentColor = color.copy(alpha = DISABLED_ALPHA),
                    checkedContainerColor = checkedColors.container,
                    checkedContentColor = checkedColors.content,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp),
                interactionSource = interactionSource,
                modifier = Modifier
                    .animateWidth(interactionSource)
                    .heightIn(min = PlayerControls.BarButtonSize, max = PlayerControls.BarButtonSize)
                    .widthIn(min = PlayerControls.BarButtonSize)
                    .tooltip(label)
                    .semantics { contentDescription = label },
            ) {
                Text(text = text, style = playerControlLabelStyle(), maxLines = 1)
            }
        },
        menuContent = { menuState -> PlayerMenuItem(label, onClick, menuState::dismiss) },
    )

/** A player's icon control: a plain icon button, or - with [checked] - a toggle, squared in the player's checked colours while on. */
@Composable
private fun PlayerIconButton(
    checked: Boolean?,
    onClick: () -> Unit,
    color: Color,
    enabled: Boolean,
    modifier: Modifier,
    containerColor: Color = Color.Transparent,
    edge: ContainerEdge? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    if (checked == null) {
        IconButton(
            onClick = onClick,
            shapes = iconButtonPressShapes(edge),
            enabled = enabled,
            colors = IconButtonColors(containerColor, color, containerColor, color.copy(alpha = DISABLED_ALPHA)),
            interactionSource = interactionSource,
            modifier = modifier,
            content = content,
        )
    } else {
        val checkedColors = LocalPlayerCheckedColors.current
        IconToggleButton(
            checked = checked,
            onCheckedChange = { onClick() },
            shapes = iconTogglePressShapes(edge),
            enabled = enabled,
            colors = IconToggleButtonColors(
                containerColor = containerColor,
                contentColor = color,
                disabledContainerColor = containerColor,
                disabledContentColor = color.copy(alpha = DISABLED_ALPHA),
                checkedContainerColor = checkedColors.container,
                checkedContentColor = checkedColors.content,
            ),
            interactionSource = interactionSource,
            modifier = modifier,
            content = content,
        )
    }
}

/** A control as the group's overflow menu lists it, should the bar ever run out of room for it. */
@Composable
internal fun PlayerMenuItem(label: String, onClick: (() -> Unit)?, dismiss: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        onClick = {
            dismiss()
            onClick?.invoke()
        },
        enabled = onClick != null,
    )
}

/** What a control that cannot act right now keeps of its colour. */
internal const val DISABLED_ALPHA = 0.38f

@Composable
@ReadOnlyComposable
private fun playerControlLabelStyle() =
    MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
