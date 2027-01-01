@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.lhacenmed.sona.feature.download.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.SonaSlider
import com.lhacenmed.sona.core.designsystem.component.actionButton
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialog
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialogOption
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.buttonPressShapes
import com.lhacenmed.sona.core.model.DEFAULT_FILE_NAME_TEMPLATE
import com.lhacenmed.sona.core.model.DownloaderPreferences
import com.lhacenmed.sona.core.model.FILE_NAME_BASENAME
import com.lhacenmed.sona.core.model.FILE_NAME_EXTENSION
import com.lhacenmed.sona.core.model.FileNameTemplates
import com.lhacenmed.sona.core.model.SponsorSegment
import com.lhacenmed.sona.core.model.TITLE_FILE_NAME_TEMPLATE
import com.lhacenmed.sona.core.model.UpdateInterval
import com.lhacenmed.sona.core.model.YtDlpChannel
import com.lhacenmed.sona.feature.download.R
import com.lhacenmed.sona.feature.download.rememberDownloadFolderPicker
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.drop

/** Where yt-dlp's SponsorBlock options are described - what Seal's dialog links to. */
private const val SPONSOR_BLOCK_REFERENCE = "https://github.com/yt-dlp/yt-dlp#sponsorblock-options"

/** What each way yt-dlp updates itself is called. */
private val UpdateInterval?.labelRes: Int
    get() = when (this) {
        null -> R.string.downloads_settings_auto_update_disabled
        UpdateInterval.DAY -> R.string.downloads_settings_every_day
        UpdateInterval.WEEK -> R.string.downloads_settings_every_week
        UpdateInterval.MONTH -> R.string.downloads_settings_every_month
    }

/** A part of a dialog's content, named as Seal names one: in the theme's colour, over what it gathers. */
@Composable
private fun DialogSubtitle(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
    )
}

/**
 * How yt-dlp is kept up to date - Seal's Update dialog: the channel it is brought up to date from, and how often it does so by
 * itself. Nothing is kept until it is saved.
 */
@Composable
internal fun YtDlpUpdateDialog(
    channel: YtDlpChannel,
    autoUpdate: UpdateInterval?,
    onSave: (YtDlpChannel, UpdateInterval?) -> Unit,
    onDismiss: () -> Unit,
) {
    var pickedChannel by remember { mutableStateOf(channel) }
    var pickedInterval by remember { mutableStateOf(autoUpdate) }
    var isChoosingInterval by remember { mutableStateOf(false) }
    val cancelLabel = stringResource(DesignR.string.confirmation_dialog_cancel)
    val saveLabel = stringResource(DesignR.string.settings_dialog_save)

    SonaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.downloads_settings_update_title),
        icon = SonaIcons.SyncAlt,
        buttons = {
            actionButton(label = cancelLabel, onClick = onDismiss)
            actionButton(label = saveLabel, onClick = { onSave(pickedChannel, pickedInterval) })
        },
    ) {
        DialogSubtitle(stringResource(R.string.downloads_settings_update_channel))
        Column(modifier = Modifier.selectableGroup()) {
            YtDlpChannel.entries.forEach { option ->
                SonaDialogOption(
                    label = option.repository,
                    selected = option == pickedChannel,
                    onClick = { pickedChannel = option },
                    tag = stringResource(option.labelRes),
                )
            }
        }
        DialogSubtitle(stringResource(R.string.downloads_settings_additional_settings))
        ExposedDropdownMenuBox(expanded = isChoosingInterval, onExpandedChange = { isChoosingInterval = it }) {
            val intervalLabel = stringResource(pickedInterval.labelRes)
            OutlinedTextField(
                state = remember(intervalLabel) { TextFieldState(intervalLabel) },
                readOnly = true,
                label = { Text(stringResource(R.string.downloads_settings_auto_update)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isChoosingInterval) },
                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            )
            ExposedDropdownMenu(expanded = isChoosingInterval, onDismissRequest = { isChoosingInterval = false }) {
                (listOf(null) + UpdateInterval.entries).forEach { interval ->
                    DropdownMenuItem(
                        text = { Text(stringResource(interval.labelRes)) },
                        onClick = {
                            pickedInterval = interval
                            isChoosingInterval = false
                        },
                    )
                }
            }
        }
    }
}

/** The project each channel's builds are published by, as Seal names it. */
private val YtDlpChannel.repository: String
    get() = when (this) {
        YtDlpChannel.STABLE -> "yt-dlp"
        YtDlpChannel.NIGHTLY -> "yt-dlp-nightly-builds"
    }

private val YtDlpChannel.labelRes: Int
    get() = when (this) {
        YtDlpChannel.STABLE -> R.string.downloads_settings_channel_stable
        YtDlpChannel.NIGHTLY -> R.string.downloads_settings_channel_nightly
    }

/**
 * Which parts SponsorBlock cuts - Seal's dialog: the categories by yt-dlp's names, typed or added from the chips under them,
 * `all` for every one and `default` for Sona's own. What is not a category is left out as it is saved.
 */
@Composable
internal fun SponsorBlockDialog(picked: Set<SponsorSegment>, onSave: (Set<SponsorSegment>) -> Unit, onDismiss: () -> Unit) {
    val categories = rememberTextFieldState(SponsorSegment.entries.filter { it in picked }.joinToString(",") { it.id })
    val uriHandler = LocalUriHandler.current
    val cancelLabel = stringResource(DesignR.string.confirmation_dialog_cancel)
    val saveLabel = stringResource(DesignR.string.settings_dialog_save)
    val named = categories.text.split(',').map(String::trim)

    SonaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.downloads_settings_sponsorblock_title),
        icon = SonaIcons.MoneyOff,
        buttons = {
            actionButton(label = cancelLabel, onClick = onDismiss)
            actionButton(label = saveLabel, onClick = { onSave(segmentsNamed(named)) })
        },
    ) {
        Text(stringResource(R.string.downloads_settings_sponsorblock_categories_summary), style = MaterialTheme.typography.bodyLarge)
        OutlinedTextField(
            state = categories,
            label = { Text(stringResource(R.string.downloads_settings_sponsorblock_categories)) },
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp),
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { SuggestionChip(onClick = { categories.setTextAndPlaceCursorAtEnd(DEFAULT_SEGMENTS) }, label = { Text(DEFAULT_SEGMENTS) }) }
            item { SuggestionChip(onClick = { categories.setTextAndPlaceCursorAtEnd(ALL_SEGMENTS) }, label = { Text(ALL_SEGMENTS) }) }
            SponsorSegment.entries.filter { it.id !in named }.forEach { segment ->
                item {
                    SuggestionChip(
                        onClick = {
                            val kept = named.filter { it.isNotEmpty() && it != ALL_SEGMENTS && it != DEFAULT_SEGMENTS }
                            categories.setTextAndPlaceCursorAtEnd((kept + segment.id).joinToString(","))
                        },
                        label = { Text(segment.id) },
                    )
                }
            }
        }
        TextButton(onClick = { runCatching { uriHandler.openUri(SPONSOR_BLOCK_REFERENCE) } }, shapes = buttonPressShapes()) {
            Text(stringResource(R.string.downloads_settings_learn_more))
        }
    }
}

/** yt-dlp's name for every category at once. */
private const val ALL_SEGMENTS = "all"

/** Seal's name for the categories a download cuts until others are chosen - Sona's own. */
private const val DEFAULT_SEGMENTS = "default"

/** The categories [names] - yt-dlp's ids, [ALL_SEGMENTS] or [DEFAULT_SEGMENTS] - stand for; any other name for none. */
private fun segmentsNamed(names: List<String>): Set<SponsorSegment> = names.flatMapTo(mutableSetOf()) { name ->
    when (name) {
        ALL_SEGMENTS -> SponsorSegment.entries
        DEFAULT_SEGMENTS -> DownloaderPreferences().sponsorSegments
        else -> SponsorSegment.entries.filter { it.id == name }
    }
}

/** The archive - Seal's Edit file: what it holds, a site and a video's id to a line, edited and saved in place of it. */
@Composable
internal fun ArchiveDialog(content: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val edited = rememberTextFieldState(content)
    val cancelLabel = stringResource(DesignR.string.confirmation_dialog_cancel)
    val saveLabel = stringResource(DesignR.string.settings_dialog_save)

    SonaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.downloads_settings_edit_file),
        icon = SonaIcons.Edit,
        buttons = {
            actionButton(label = cancelLabel, onClick = onDismiss)
            actionButton(label = saveLabel, onClick = { onSave(edited.text.toString()) })
        },
    ) {
        OutlinedTextField(
            state = edited,
            label = { Text(stringResource(R.string.downloads_settings_archive_file)) },
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 10, maxHeightInLines = 10),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** The fragment counts Seal's slider stops at, in order. */
private val FragmentCounts = listOf(1, 8, 16, 24)

/** How many parts of a stream in fragments are fetched at once - Seal's Multi-threaded download, on a slider of its four. */
@Composable
internal fun ConcurrentFragmentsDialog(count: Int, onSave: (Int) -> Unit, onDismiss: () -> Unit) {
    var position by remember { mutableFloatStateOf(FragmentCounts.indexOf(count).coerceAtLeast(0).toFloat()) }
    val picked = FragmentCounts[position.roundToInt()]
    val cancelLabel = stringResource(DesignR.string.confirmation_dialog_cancel)
    val saveLabel = stringResource(DesignR.string.settings_dialog_save)

    SonaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.downloads_settings_fragments_title),
        icon = SonaIcons.OfflineBolt,
        onReset = { position = FragmentCounts.indexOf(DownloaderPreferences().concurrentFragments).toFloat() },
        canReset = picked != DownloaderPreferences().concurrentFragments,
        buttons = {
            actionButton(label = cancelLabel, onClick = onDismiss)
            actionButton(label = saveLabel, onClick = { onSave(picked) })
        },
    ) {
        Text(pluralStringResource(R.plurals.downloads_settings_fragments_count, picked, picked))
        SonaSlider(
            value = position,
            onValueChange = { position = it },
            valueRange = 0f..(FragmentCounts.size - 1).toFloat(),
            steps = FragmentCounts.size - 2,
            modifier = Modifier.padding(top = 8.dp).height(48.dp),
        )
    }
}

/** Where yt-dlp's file names are described - what Seal's output template dialog links to. */
private const val OUTPUT_TEMPLATE_REFERENCE = "https://github.com/yt-dlp/yt-dlp#output-template"

/** Where yt-dlp's folders are described - what Seal's custom command directory dialog links to. */
private const val FILESYSTEM_REFERENCE = "https://github.com/yt-dlp/yt-dlp#filesystem-options"

/** Where yt-dlp's subtitle options are described - what Seal's subtitle language dialog links to. */
private const val SUBTITLE_REFERENCE = "https://github.com/yt-dlp/yt-dlp#subtitle-options"

/** One of Seal's outlined chips under a dialog's field: [label], led by [icon], doing [onClick]. */
@Composable
private fun DialogChip(label: String, icon: ImageVector, onClick: () -> Unit) {
    AssistChip(onClick = onClick, label = { Text(label) }, leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) })
}

/**
 * The languages subtitles are downloaded in - Seal's subtitle languages dialog: the codes, comma-separated, in a field of their
 * own; Reset leaves them to the device's language and English.
 */
@Composable
internal fun SubtitleLanguagesDialog(languages: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val edited = rememberTextFieldState(languages)
    val uriHandler = LocalUriHandler.current
    val cancelLabel = stringResource(DesignR.string.confirmation_dialog_cancel)
    val saveLabel = stringResource(DesignR.string.settings_dialog_save)

    SonaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.downloads_settings_subtitle_languages),
        icon = SonaIcons.Language,
        onReset = edited::clearText,
        canReset = edited.text.isNotEmpty(),
        buttons = {
            actionButton(label = cancelLabel, onClick = onDismiss)
            actionButton(label = saveLabel, onClick = { onSave(edited.text.toString()) })
        },
    ) {
        Text(stringResource(R.string.downloads_settings_subtitle_languages_summary))
        OutlinedTextField(
            state = edited,
            label = { Text(stringResource(R.string.downloads_settings_subtitle_languages)) },
            placeholder = { Text(stringResource(R.string.downloads_settings_subtitle_languages_default)) },
            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace),
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
            onKeyboardAction = { onSave(edited.text.toString()) },
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            DialogChip(stringResource(R.string.downloads_settings_ytdlp_docs), SonaIcons.OpenInNew) { runCatching { uriHandler.openUri(SUBTITLE_REFERENCE) } }
        }
    }
}

/** What files are named by with [template], in plain words. */
@Composable
internal fun fileNameTemplateLabel(template: String): String = stringResource(
    when (template) {
        TITLE_FILE_NAME_TEMPLATE -> R.string.downloads_settings_file_name_title
        DEFAULT_FILE_NAME_TEMPLATE -> R.string.downloads_settings_file_name_title_and_id
        else -> R.string.downloads_settings_custom_template
    },
)

/**
 * How downloads' files are named - Seal's output template dialog: by title alone, by title and id, or by a custom template,
 * which has to keep the title and the extension.
 */
@Composable
internal fun OutputTemplateDialog(template: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var picked by remember { mutableIntStateOf(FileNameTemplates.indexOf(template).takeIf { it >= 0 } ?: FileNameTemplates.size) }
    val custom = rememberTextFieldState(template.takeIf { it !in FileNameTemplates } ?: DEFAULT_FILE_NAME_TEMPLATE)
    val customTemplate = custom.text.toString()
    val isCustomValid = FILE_NAME_BASENAME in customTemplate && customTemplate.endsWith(FILE_NAME_EXTENSION)
    LaunchedEffect(custom) { snapshotFlow { custom.text.toString() }.drop(1).collect { picked = FileNameTemplates.size } }
    val uriHandler = LocalUriHandler.current
    val cancelLabel = stringResource(DesignR.string.confirmation_dialog_cancel)
    val saveLabel = stringResource(DesignR.string.settings_dialog_save)
    val monospace = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace)

    SonaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.downloads_settings_output_template_title),
        icon = SonaIcons.FolderSpecial,
        buttons = {
            actionButton(label = cancelLabel, onClick = onDismiss)
            actionButton(
                label = saveLabel,
                enabled = picked < FileNameTemplates.size || isCustomValid,
                onClick = { onSave(FileNameTemplates.getOrNull(picked) ?: customTemplate) },
            )
        },
    ) {
        Text(stringResource(R.string.downloads_settings_output_template_summary), style = MaterialTheme.typography.bodyLarge)
        Column(modifier = Modifier.selectableGroup().padding(top = 12.dp)) {
            FileNameTemplates.forEachIndexed { index, option ->
                SonaDialogOption(label = fileNameTemplateLabel(option), selected = picked == index, onClick = { picked = index })
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 12.dp)) {
                RadioButton(selected = picked == FileNameTemplates.size, onClick = { picked = FileNameTemplates.size })
                OutlinedTextField(
                    state = custom,
                    label = { Text(stringResource(R.string.downloads_settings_custom_template)) },
                    textStyle = monospace,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    isError = !isCustomValid,
                    supportingText = {
                        Text(
                            stringResource(R.string.downloads_settings_template_required, FILE_NAME_BASENAME, FILE_NAME_EXTENSION),
                            fontFamily = FontFamily.Monospace,
                        )
                    },
                    modifier = Modifier.padding(start = 8.dp).weight(1f),
                )
            }
        }
        TextButton(onClick = { runCatching { uriHandler.openUri(OUTPUT_TEMPLATE_REFERENCE) } }, shapes = buttonPressShapes()) {
            Text(stringResource(R.string.downloads_settings_learn_more))
        }
    }
}

/**
 * Where what downloads with a command is saved - Seal's custom command directory dialog: the folder as yt-dlp's `-P` takes it,
 * typed or picked; left empty, each kind's own folder.
 */
@Composable
internal fun CommandFolderDialog(folder: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val edited = rememberTextFieldState(folder)
    val pickFolder = rememberDownloadFolderPicker(edited::setTextAndPlaceCursorAtEnd)
    fun save() = onSave(edited.text.trim().trimEnd('/').toString())
    val uriHandler = LocalUriHandler.current
    val cancelLabel = stringResource(DesignR.string.confirmation_dialog_cancel)
    val saveLabel = stringResource(DesignR.string.settings_dialog_save)

    SonaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.downloads_settings_command_folder_title),
        icon = SonaIcons.Folder,
        buttons = {
            actionButton(label = cancelLabel, onClick = onDismiss)
            actionButton(label = saveLabel, onClick = ::save)
        },
    ) {
        Text(stringResource(R.string.downloads_settings_command_folder_summary), style = MaterialTheme.typography.bodyLarge)
        OutlinedTextField(
            state = edited,
            leadingIcon = { Text(stringResource(R.string.downloads_settings_command_folder_flag), fontFamily = FontFamily.Monospace) },
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            onKeyboardAction = { save() },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            DialogChip(stringResource(R.string.downloads_settings_folder_picker), SonaIcons.FolderOpen, pickFolder)
            DialogChip(stringResource(R.string.downloads_settings_ytdlp_docs), SonaIcons.OpenInNew) { runCatching { uriHandler.openUri(FILESYSTEM_REFERENCE) } }
        }
    }
}
