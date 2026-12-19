package com.lhacenmed.sona.core.designsystem.component.dialog

import com.lhacenmed.sona.core.designsystem.component.listRowClip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.ButtonGroupScope
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lhacenmed.sona.core.designsystem.R
import com.lhacenmed.sona.core.designsystem.component.LocalRowGroupContainerColor
import com.lhacenmed.sona.core.designsystem.component.SonaActionButtonGroup
import com.lhacenmed.sona.core.designsystem.component.actionButton
import com.lhacenmed.sona.core.designsystem.effect.ProvideSonaHaptics
import com.lhacenmed.sona.core.designsystem.component.SonaSwitch

/** Material's widest dialog, so one never stretches across a tablet or a landscape screen. */
private val DialogMaxWidth = 560.dp

/** The room a dialog leaves between itself and the window's edges. */
private val DialogMargin = 24.dp

/** How far everything in a dialog stands in from its edges - all but an option's press, which reaches them. */
private val DialogPadding = 24.dp

/** How far below its top edge a working dialog's progress line runs - within the room [DialogPadding] keeps above its title. */
private val WorkingLineInset = 10.dp

/**
 * The one dialog in the app - ArchiveTune's `DefaultDialog`: a surface in Material's dialog shape and
 * colour, [icon] centred over [title], [content], then [buttons] at the end. Every dialog has both, so every one
 * opens the same way: what it is about at a glance, then its name.
 *
 * [buttons] are a [SonaActionButtonGroup]'s, declared as it declares them: the way out first, the
 * action last. [onReset], for a dialog that edits a value, adds Reset at the start of the row, apart
 * from the rest - where ArchiveTune puts it - since it answers the dialog rather than closing it.
 *
 * The title and the buttons stay put while [content] scrolls, so a dialog is never taller than the
 * screen and its buttons are never out of reach - with the keyboard up, too.
 *
 * A press anywhere off it dismisses it, as back does: the dialog is all its window holds - see
 * [dialogSize] - so everywhere else is outside it.
 *
 * While [isWorking] - what it started still under way - a progress line runs just inside its top edge, over the room the
 * dialog keeps there: nothing in it moves, and it is no taller, as the work starts and ends.
 */
@Composable
fun SonaDialog(
    onDismissRequest: () -> Unit,
    buttons: ButtonGroupScope.() -> Unit,
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onReset: (() -> Unit)? = null,
    isWorking: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        // Its own window, with its own haptics: gated as every window's are.
        ProvideSonaHaptics {
            Surface(
                modifier = modifier.dialogSize(),
                shape = AlertDialogDefaults.shape,
                color = AlertDialogDefaults.containerColor,
                tonalElevation = AlertDialogDefaults.TonalElevation,
            ) {
                Box {
                    Column(modifier = Modifier.padding(vertical = DialogPadding)) {
                        DialogHeader(title = title, icon = icon)
                        // The scroll spans the dialog's whole width and its content stands in from inside it, so a
                        // row can reach the dialog's edges - see [SonaDialogOption] - without being cut off.
                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = DialogPadding),
                        ) {
                            // Rows grouped in it stand one tone above it, as they stand above a sheet - not below it.
                            CompositionLocalProvider(
                                LocalContentColor provides AlertDialogDefaults.textContentColor,
                                LocalRowGroupContainerColor provides MaterialTheme.colorScheme.surfaceContainerHighest,
                            ) {
                                content()
                            }
                        }
                        DialogButtons(buttons = buttons, onReset = onReset)
                    }
                    if (isWorking) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(horizontal = DialogPadding, vertical = WorkingLineInset),
                        )
                    }
                }
            }
        }
    }
}

/**
 * As wide as its window allows less [DialogMargin] each side, no wider than [DialogMaxWidth], and no taller
 * than the window less its margins - its content scrolling past that. The margins are left out of its size,
 * not padded around it: the window centres what it holds, and a press anywhere off the dialog itself is
 * outside it.
 */
private fun Modifier.dialogSize(): Modifier = layout { measurable, constraints ->
    val margin = DialogMargin.roundToPx()
    val width = minOf(constraints.maxWidth - 2 * margin, DialogMaxWidth.roundToPx()).coerceAtLeast(0)
    val maxHeight = if (constraints.hasBoundedHeight) (constraints.maxHeight - 2 * margin).coerceAtLeast(0) else Constraints.Infinity
    val placeable = measurable.measure(Constraints(minWidth = width, maxWidth = width, maxHeight = maxHeight))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/**
 * One choice in a dialog's list of them - a radio button and its label, over its [summary] where it says what the
 * label cannot, and [tag] at its end where it has one - Seal's Stable, Nightly - the whole row the target, its press reaching the dialog's edges as a list row's does while what it
 * holds stays in line with the rest. The rows go in a column marked `selectableGroup`, so they are read out as one set.
 * One not [enabled] - not open to what was picked - is shown faded and cannot be chosen; its [summary] says why.
 */
@Composable
fun SonaDialogOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    summary: String? = null,
    tag: String? = null,
    // Outlined for a note - Experimental - rather than a highlight.
    isTagOutlined: Boolean = false,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .acrossDialog()
            .listRowClip()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .alpha(if (enabled) 1f else DISABLED_OPTION_ALPHA)
            .padding(horizontal = DialogPadding, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        if (summary == null) {
            Text(text = label, modifier = Modifier.padding(start = 16.dp))
        } else {
            Column(modifier = Modifier.padding(start = 16.dp)) {
                Text(text = label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                Text(text = summary, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (tag != null) {
            Spacer(modifier = Modifier.weight(1f))
            Surface(
                shape = CircleShape,
                color = if (isTagOutlined) Color.Transparent else MaterialTheme.colorScheme.primary,
                contentColor = if (isTagOutlined) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimary,
                border = if (isTagOutlined) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                modifier = Modifier.padding(start = 12.dp),
            ) {
                Text(text = tag, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            }
        }
    }
}

/** Material's faded content, for an option that cannot be chosen. */
private const val DISABLED_OPTION_ALPHA = 0.38f

/**
 * A box a dialog's answer can be given with - "Don't ask again": a checkbox and its [label], the whole row the target, its
 * press reaching the dialog's edges as a [SonaDialogOption]'s does.
 */
@Composable
fun SonaDialogCheckbox(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .acrossDialog()
            .listRowClip()
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
            .padding(horizontal = DialogPadding, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(text = label, modifier = Modifier.padding(start = 16.dp))
    }
}

/**
 * Something a dialog does or not, with a choice behind it - [label] over [summary], then a switch past a divider:
 * the row's press opens the choice, [onClick], and the switch turns the whole of it on or off. Its press reaches
 * the dialog's edges as a [SonaDialogOption]'s does.
 */
@Composable
fun SonaDialogSwitch(
    label: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .acrossDialog()
            .listRowClip()
            .clickable(onClick = onClick)
            .padding(horizontal = DialogPadding, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(text = summary, style = MaterialTheme.typography.bodyMedium)
        }
        VerticalDivider(modifier = Modifier.padding(horizontal = 16.dp).height(32.dp))
        SonaSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * Spreads what is laid out within the dialog's padding over it, out to the dialog's edges either side - for a
 * row whose press shows across the whole dialog, which then stands its own content in by [DialogPadding].
 */
private fun Modifier.acrossDialog(): Modifier = layout { measurable, constraints ->
    val inset = DialogPadding.roundToPx()
    val width = constraints.maxWidth + 2 * inset
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-inset, 0) }
}

/** The icon over the title, both centred - Material's dialog with an icon. */
@Composable
private fun ColumnScope.DialogHeader(title: String, icon: ImageVector) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = AlertDialogDefaults.iconContentColor,
        modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp),
    )
    Text(
        text = title,
        style = MaterialTheme.typography.headlineSmall,
        color = AlertDialogDefaults.titleContentColor,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .align(Alignment.CenterHorizontally)
            .padding(start = DialogPadding, end = DialogPadding, bottom = 16.dp),
    )
}

@Composable
private fun DialogButtons(buttons: ButtonGroupScope.() -> Unit, onReset: (() -> Unit)?) {
    // Read here rather than inside the group: a group builds its items outside composition.
    val resetLabel = stringResource(R.string.dialog_reset)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = DialogPadding, end = DialogPadding, top = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onReset != null) {
            SonaActionButtonGroup { actionButton(label = resetLabel, onClick = onReset) }
        }
        Spacer(modifier = Modifier.weight(1f))
        SonaActionButtonGroup(content = buttons)
    }
}
