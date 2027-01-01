package com.lhacenmed.sona.feature.library.playlist

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.lhacenmed.sona.core.designsystem.component.actionButton
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaConfirmationDialog
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialog
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialogOption
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.model.Playlist
import com.lhacenmed.sona.feature.library.PlaylistNameDialog
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.core.designsystem.R as DesignR

/**
 * Which folder [playlists] go into: one there is among [folders], a new one, or - for any in one already - none. A new folder is
 * named over this rather than in its place, so cancelling the name comes back to those there are.
 */
@Composable
internal fun MoveToFolderDialog(playlists: List<Playlist>, folders: List<String>, onDismiss: () -> Unit, onMove: (folder: String?) -> Unit) {
    var isNamingFolder by remember { mutableStateOf(false) }
    // Read here rather than inside the buttons: they are built outside composition.
    val cancelLabel = stringResource(DesignR.string.confirmation_dialog_cancel)
    SonaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.options_move_to_folder),
        icon = SonaIcons.Folder,
        buttons = { actionButton(label = cancelLabel, onClick = onDismiss) },
    ) {
        Column(modifier = Modifier.selectableGroup()) {
            folders.forEach { folder ->
                SonaDialogOption(label = folder, selected = playlists.all { it.folder == folder }, onClick = { onMove(folder) })
            }
            if (folders.isNotEmpty()) HorizontalDivider()
            if (playlists.any { it.folder != null }) {
                SonaDialogOption(label = stringResource(R.string.playlists_no_folder), selected = false, onClick = { onMove(null) })
            }
            SonaDialogOption(label = stringResource(R.string.playlists_new_folder), selected = false, onClick = { isNamingFolder = true })
        }
    }
    if (isNamingFolder) {
        FolderNameDialog(
            title = stringResource(R.string.playlists_new_folder),
            confirmLabel = stringResource(R.string.library_create),
            takenNames = folders,
            onDismiss = { isNamingFolder = false },
            onConfirm = onMove,
        )
    }
}

/** Asks for a folder's name - see [PlaylistNameDialog]. */
@Composable
internal fun FolderNameDialog(title: String, confirmLabel: String, takenNames: List<String>, onDismiss: () -> Unit, onConfirm: (String) -> Unit, initialName: String = "") =
    PlaylistNameDialog(
        dialogTitle = title,
        confirmLabel = confirmLabel,
        initialName = initialName,
        takenNames = takenNames,
        onDismiss = onDismiss,
        onConfirm = onConfirm,
        icon = SonaIcons.Folder,
        takenMessage = stringResource(R.string.playlists_folder_name_taken),
    )

/** Confirms deleting the folder [name]: only the folder, what it holds going back among the playlists. */
@Composable
internal fun DeleteFolderDialog(name: String, onDismiss: () -> Unit, onDelete: (onFinished: (succeeded: Boolean) -> Unit) -> Unit) =
    SonaConfirmationDialog(
        title = stringResource(R.string.playlists_delete_folder),
        icon = SonaIcons.Delete,
        message = stringResource(R.string.playlists_delete_folder_message, name),
        confirmLabel = stringResource(DesignR.string.action_delete),
        successMessage = stringResource(R.string.playlists_delete_folder_done),
        failureMessage = stringResource(R.string.playlists_delete_folder_failed),
        onDismiss = onDismiss,
        operation = onDelete,
    )
