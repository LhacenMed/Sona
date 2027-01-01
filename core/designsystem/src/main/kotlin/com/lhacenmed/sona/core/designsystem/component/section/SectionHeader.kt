package com.lhacenmed.sona.core.designsystem.component.section

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.R
import com.lhacenmed.sona.core.designsystem.component.SonaIconButtonGroup
import com.lhacenmed.sona.core.designsystem.component.TopBarAction
import com.lhacenmed.sona.core.designsystem.component.iconButton
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.designsystem.theme.buttonPressShapes
import java.text.NumberFormat

/**
 * The heading of one section of a list - "Albums", "Tracks", "Contributors": Auxio's `item_header`, the one
 * heading every sectioned list in the app has, a detail screen's and a settings screen's alike. Only ever
 * laid out by [section] and [ColumnSection].
 *
 * Every section folds: a press anywhere on its heading collapses it to the heading alone and back - the
 * widest target there is, so the heading needs no button of its own for it. The press shows from side to side, as the
 * line above it runs: a heading parts the list, and is no row of it to take a row's shape. What acts on the section sits
 * at its end - its [actions], as one group of buttons like a top bar's - and takes its own presses. One that shows only the
 * first of its [count] rows ends in [onSeeAll], which opens them all.
 */
@Composable
internal fun SectionHeader(
    title: String,
    isCollapsed: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    actions: List<TopBarAction> = emptyList(),
    count: Int? = null,
    onSeeAll: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                onClickLabel = stringResource(if (isCollapsed) R.string.section_expand else R.string.section_collapse),
                onClick = onToggle,
            )
            .semantics { heading() }
            .heightIn(min = 48.dp)
            .padding(start = 16.dp, end = if (actions.isEmpty() && onSeeAll == null) 16.dp else 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(SonaComponentStyle.ItemSpacing)) {
            Text(text = title, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.secondary)
            if (count != null) {
                Text(text = NumberFormat.getIntegerInstance().format(count), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (onSeeAll != null) {
            // Set among the heading's own padding rather than over it: a press still takes all around it.
            TextButton(
                onClick = onSeeAll,
                shapes = buttonPressShapes(),
                modifier = Modifier.height(32.dp),
                contentPadding = PaddingValues(start = 12.dp, end = 4.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
            ) {
                Text(stringResource(R.string.section_see_all))
                Icon(SonaIcons.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
        if (actions.isNotEmpty()) {
            val onColors = IconButtonDefaults.filledTonalIconButtonColors()
            SonaIconButtonGroup {
                actions.forEach { action ->
                    iconButton(icon = action.icon, label = action.label, onClick = action.onClick, enabled = action.enabled, colors = onColors.takeIf { action.isOn })
                }
            }
        }
    }
}
