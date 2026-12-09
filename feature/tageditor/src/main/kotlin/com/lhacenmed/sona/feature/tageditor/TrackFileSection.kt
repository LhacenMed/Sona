package com.lhacenmed.sona.feature.tageditor

import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.common.storage.storageFolderAt
import com.lhacenmed.sona.core.common.storage.storageFolderPathOf
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.SonaIconButton
import com.lhacenmed.sona.core.designsystem.component.actionButton
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialog
import com.lhacenmed.sona.core.designsystem.component.section.ColumnSection
import com.lhacenmed.sona.core.designsystem.component.sheet.SonaBottomSheet
import com.lhacenmed.sona.core.designsystem.component.sheet.SonaOptionRow
import com.lhacenmed.sona.core.designsystem.component.toast
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.downloader.FileFormat
import com.lhacenmed.sona.core.downloader.RuntimeState
import com.lhacenmed.sona.core.model.Track
import java.io.File
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.TextRange

/**
 * The track's file, at the editor's foot: its name, its format and where it is - each changed in place: its whole name typed in
 * its field, extension and all; turned into another format; or moved to a folder picked with Android's own picker - see
 * [TrackFileChanges] - with how long it is and its bitrate. Whatever Android asks before a file is changed is asked first.
 */
@Composable
internal fun ColumnScope.TrackFileSection(track: Track, bitrateKbps: Long?, viewModel: TagEditorViewModel) {
    val context = LocalContext.current
    val file = File(track.path)
    var isChoosingFormat by rememberSaveable { mutableStateOf(false) }
    // What is to be done once Android lets Sona change the file.
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val requestAccess = rememberFileAccessRequest(onGranted = {
        pending?.invoke()
        pending = null
    })
    fun whenAllowed(change: () -> Unit) {
        pending = change
        requestAccess()
    }
    val notOnDevice = stringResource(R.string.tag_editor_folder_not_on_device)
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        tree ?: return@rememberLauncherForActivityResult
        val folder = storageFolderPathOf(tree)?.let(::storageFolderAt) ?: return@rememberLauncherForActivityResult context.toast(notOnDevice)
        whenAllowed { viewModel.moveTo(folder) }
    }

    ColumnSection(title = stringResource(R.string.tag_editor_file)) {
        FileNameField(file, track.isVideo, viewModel, onChange = { name -> whenAllowed { viewModel.changeFileName(name) } })
        FileFact(label = stringResource(R.string.tag_editor_format), value = file.extension.uppercase(), onClick = { isChoosingFormat = true })
        FileFact(label = stringResource(R.string.tag_editor_duration), value = formatDuration(track.durationMs))
        bitrateKbps?.let { FileFact(label = stringResource(R.string.tag_editor_bitrate), value = stringResource(R.string.tag_editor_kbps, it)) }
        FileFact(
            label = stringResource(R.string.tag_editor_path),
            value = file.parent.orEmpty().removePrefix(Environment.getExternalStorageDirectory().path).trimStart('/').ifEmpty { file.parent.orEmpty() },
            onClick = { folderPicker.launch(null) },
        )
    }

    if (isChoosingFormat) {
        FormatSheet(file, track.isVideo, viewModel, onConvert = { format -> whenAllowed { viewModel.convertTo(format) } }, onDismiss = { isChoosingFormat = false })
    }
}

/**
 * [file]'s whole name, to type over - extension and all - and give it with Done or the field's tick. What it cannot be is said
 * under it as it is typed - see [fileNameProblem] - and so is an extension of another format, which the file is turned into,
 * where the downloader that converts is here.
 */
@Composable
private fun FileNameField(file: File, isVideo: Boolean, viewModel: TagEditorViewModel, onChange: (String) -> Unit) {
    val converterState by viewModel.converterState.collectAsStateWithLifecycle()
    // Started afresh on the file's name each time it changes, so a name given is what the field then holds.
    val text = remember(file.name) { TextFieldState(file.name) }
    val typed = text.text.toString()
    val problem = fileNameProblem(file, typed, isVideo)
    val extension = typed.trim().substringAfterLast('.', missingDelimiterValue = "")
    val converts = problem == null && !extension.equals(file.extension, ignoreCase = true)
    val canChange = typed.trim() != file.name && problem == null && (!converts || converterState == RuntimeState.Installed)
    val change = { if (canChange) onChange(typed) }
    OutlinedTextField(
        state = text,
        label = { Text(stringResource(R.string.tag_editor_name)) },
        isError = problem != null,
        supportingText = when {
            problem == FileNameProblem.EMPTY -> ({ Text(stringResource(R.string.tag_editor_name_empty)) })
            problem == FileNameProblem.TAKEN -> ({ Text(stringResource(R.string.tag_editor_file_exists, typed.trim())) })
            problem == FileNameProblem.UNSUPPORTED_EXTENSION -> ({ Text(stringResource(R.string.tag_editor_name_unsupported, extension)) })
            converts && converterState != RuntimeState.Installed -> ({ Text(stringResource(R.string.tag_editor_convert_needs_downloader)) })
            converts -> ({ Text(stringResource(R.string.tag_editor_name_converts, extension.uppercase())) })
            else -> null
        },
        trailingIcon = {
            SonaIconButton(onClick = change, icon = SonaIcons.Check, contentDescription = stringResource(DesignR.string.action_rename), enabled = canChange)
        },
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        onKeyboardAction = { change() },
        modifier = Modifier.fillMaxWidth().padding(horizontal = SonaComponentStyle.ContentHorizontalPadding, vertical = 8.dp),
    )
}

/** A file's name to change - its extension kept - with Cancel, then Rename: a track's here, a download's before or once saved. */
@Composable
fun RenameFileDialog(name: String, onRename: (String) -> Unit, onDismiss: () -> Unit) {
    // Selected whole as it opens, as a file manager's rename is: typed over, or moved through.
    val text = rememberTextFieldState(name, initialSelection = TextRange(0, name.length))
    val typed = text.text.toString()
    val canRename = typed.isNotBlank() && typed.trim() != name
    val cancelLabel = stringResource(DesignR.string.confirmation_dialog_cancel)
    val renameLabel = stringResource(DesignR.string.action_rename)
    SonaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.tag_editor_rename_title),
        icon = SonaIcons.DriveFileRenameOutline,
        buttons = {
            actionButton(label = cancelLabel, onClick = onDismiss)
            actionButton(label = renameLabel, enabled = canRename, onClick = {
                onRename(typed)
                onDismiss()
            })
        },
    ) {
        OutlinedTextField(
            state = text,
            label = { Text(stringResource(R.string.tag_editor_name)) },
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            onKeyboardAction = {
                if (canRename) {
                    onRename(typed)
                    onDismiss()
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * The formats the file can be turned into - those every part of the app reads, edits and plays: see [FileFormat]. Converting
 * needs the downloader, which brings FFmpeg: where it is not here, the sheet offers it first.
 */
@Composable
private fun FormatSheet(file: File, isVideo: Boolean, viewModel: TagEditorViewModel, onConvert: (FileFormat) -> Unit, onDismiss: () -> Unit) {
    val converterState by viewModel.converterState.collectAsStateWithLifecycle()
    val canConvert = converterState == RuntimeState.Installed
    SonaBottomSheet(title = stringResource(R.string.tag_editor_convert_title), onDismissRequest = onDismiss) {
        if (!canConvert) {
            SonaOptionRow(label = stringResource(R.string.tag_editor_convert_needs_downloader), icon = SonaIcons.Extension, onClick = viewModel::onGetConverter)
        }
        FileFormat.choicesFor(file, isVideo).forEach { format ->
            SonaOptionRow(
                label = format.extension.uppercase(),
                icon = if (format.isVideo) SonaIcons.VideoFile else SonaIcons.AudioFile,
                onClick = {
                    if (canConvert) onConvert(format) else viewModel.onGetConverter()
                    dismiss()
                },
            )
        }
    }
}
