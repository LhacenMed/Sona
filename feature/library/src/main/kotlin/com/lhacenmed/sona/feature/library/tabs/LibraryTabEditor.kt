@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.lhacenmed.sona.feature.library.tabs

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.lhacenmed.sona.core.designsystem.component.tip.tipAnchor
import com.lhacenmed.sona.core.designsystem.component.tip.rememberTipDone
import com.lhacenmed.sona.core.designsystem.component.tip.Tip
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialog
import com.lhacenmed.sona.core.designsystem.component.actionButton
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.datastore.LibraryTab
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.LocalDragHandle
import com.lhacenmed.sona.core.designsystem.component.SonaSwitch
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.feature.library.ReorderableRows
import com.lhacenmed.sona.feature.library.rememberReorderableRows
import com.lhacenmed.sona.feature.library.reorderableRows

/** The library's tabs as one group of rows - shown or hidden by their switches, put in order by their handles. */
class LibraryTabEditor internal constructor(
    internal val rows: ReorderableRows<LibraryTabRow>,
    internal val viewModel: LibraryTabsViewModel,
    /**
     * The tab the library opens on, as kept - not as a drag has it for the moment - so the row that says so stays the one
     * it is until the drop, and no row grows or shrinks under the finger.
     */
    internal val openedAtLaunch: LibraryTab?,
    /** Whether [openedAtLaunch] was chosen, rather than the first tab of songs, which it follows otherwise. */
    internal val isLaunchTabChosen: Boolean,
    /** Asks before opening the library on a tab, or on its first tab of songs again - see [LaunchTabDialog]. */
    internal val askLaunchTab: (LibraryTabRow) -> Unit,
)

/**
 * The one editor of the library's tabs - Settings' Library tabs and the setup's step alike, so both show the same rows and
 * write the same settings. Its rows are laid in [listState]'s list with [libraryTabRows].
 */
@Composable
fun rememberLibraryTabEditor(listState: LazyListState): LibraryTabEditor {
    val viewModel: LibraryTabsViewModel = hiltViewModel()
    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    // Videos keep their place first, a group of their own: only the tabs of songs are put in order among themselves.
    val rows = rememberReorderableRows(tabs, key = { it.tab.name }, listState, groupOf = { it.tab == LibraryTab.VIDEOS }, onReorder = viewModel::arrange)
    val launchTab by viewModel.launchTab.collectAsStateWithLifecycle()
    val chosenLaunchTab by viewModel.chosenLaunchTab.collectAsStateWithLifecycle()
    var asked by remember { mutableStateOf<LibraryTabRow?>(null) }
    asked?.let { row ->
        LaunchTabDialog(
            row = row,
            resets = row.tab == chosenLaunchTab,
            onConfirm = { viewModel.setLaunchTab(if (row.tab == chosenLaunchTab) null else row.tab) },
            onDismiss = { asked = null },
        )
    }
    val onHeld = rememberTipDone(Tip.LIBRARY_TAB_HOLD)
    return LibraryTabEditor(
        rows = rows,
        viewModel = viewModel,
        openedAtLaunch = launchTab,
        isLaunchTabChosen = chosenLaunchTab != null,
        askLaunchTab = { row ->
            onHeld()
            asked = row
        },
    )
}

/**
 * Asks before [row]'s tab is the one the library opens on - and shows it, if it is hidden - or, where it was chosen to
 * already and [resets], before the library opens on its first tab of songs again, following the order as it changes.
 */
@Composable
private fun LaunchTabDialog(row: LibraryTabRow, resets: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val cancel = stringResource(DesignR.string.confirmation_dialog_cancel)
    val title = stringResource(if (resets) R.string.library_tabs_reset_launch else R.string.library_tabs_open_at_launch)
    val confirm = if (resets) stringResource(DesignR.string.dialog_reset) else title
    val message =
        when {
            resets -> stringResource(R.string.library_tabs_reset_launch_message)
            row.isVisible -> stringResource(R.string.library_tabs_open_at_launch_message, row.tab.label)
            else -> stringResource(R.string.library_tabs_open_hidden_at_launch_message, row.tab.label)
        }
    SonaDialog(
        onDismissRequest = onDismiss,
        title = title,
        icon = SonaIcons.Home,
        buttons = {
            actionButton(label = cancel, onClick = onDismiss)
            actionButton(
                label = confirm,
                onClick = {
                    onConfirm()
                    onDismiss()
                },
            )
        },
    ) {
        Text(message)
    }
}

/**
 * [editor]'s rows: one connected group, each row a tab - tapped or switched to show it, dragged by its handle, held to
 * open the library on it, or held where it was chosen to, to open on the first tab of songs again - inset
 * [horizontalPadding] from the list's sides, in [colors], each arriving as [arrival] of its place in the group says.
 */
fun LazyListScope.libraryTabRows(
    editor: LibraryTabEditor,
    horizontalPadding: Dp = 16.dp,
    colors: @Composable () -> ListItemColors = { ListItemDefaults.segmentedColors() },
    arrival: @Composable (index: Int) -> Modifier = { Modifier },
) {
    reorderableRows(editor.rows, key = { it.tab.name }) { row ->
        val tabs = editor.rows.rows
        val visibleCount = tabs.count { it.isVisible }
        // Disabled rather than allowed-then-ignored, so the last visible tab's switch visibly can't be turned off.
        val canToggle = !(row.isVisible && visibleCount <= 1)
        val toggle = { editor.viewModel.setTabVisible(row.tab, !row.isVisible) }
        val isOpenedAtLaunch = row.tab == editor.openedAtLaunch
        // Held to choose where the library opens; the tab it opens on by itself has nothing to hold for.
        val canHold = !isOpenedAtLaunch || editor.isLaunchTabChosen
        SegmentedListItem(
            onClick = toggle,
            onLongClick = if (canHold) { { editor.askLaunchTab(row) } } else null,
            onLongClickLabel = stringResource(if (isOpenedAtLaunch) DesignR.string.dialog_reset else R.string.library_tabs_open_at_launch),
            enabled = canToggle,
            shapes = ListItemDefaults.segmentedShapes(index = tabs.indexOf(row), count = tabs.size),
            colors = colors(),
            modifier = Modifier
                .padding(horizontal = horizontalPadding)
                .padding(bottom = ListItemDefaults.SegmentedGap)
                .tipAnchor(Tip.LIBRARY_TAB_HOLD, available = row == tabs.firstOrNull { it.isVisible && it.tab != editor.openedAtLaunch })
                .then(arrival(tabs.indexOf(row))),
            leadingContent = {
                // Videos stay first, so theirs is no handle - only their mark.
                if (row.tab == LibraryTab.VIDEOS) {
                    Icon(imageVector = SonaIcons.Video, contentDescription = null)
                } else {
                    Icon(
                        imageVector = SonaIcons.DragHandle,
                        contentDescription = stringResource(DesignR.string.list_row_reorder),
                        modifier = LocalDragHandle.current ?: Modifier,
                    )
                }
            },
            trailingContent = { SonaSwitch(checked = row.isVisible, onCheckedChange = null, enabled = canToggle) },
            supportingContent = if (isOpenedAtLaunch) {
                { Text(stringResource(R.string.library_tabs_opened_at_launch)) }
            } else {
                null
            },
        ) {
            Text(row.tab.label)
        }
    }
}
