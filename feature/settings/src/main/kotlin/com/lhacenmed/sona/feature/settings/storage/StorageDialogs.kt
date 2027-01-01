package com.lhacenmed.sona.feature.settings.storage

import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialog
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialogCheckbox
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.feature.download.UnfinishedDownload
import com.lhacenmed.sona.feature.settings.R
import kotlin.time.Duration.Companion.days
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.actionButton
import com.lhacenmed.sona.feature.download.R as DownloadR

/** How long a download has to have stood still to be picked for deletion without being asked: one of this week may still be wanted. */
private val OldAfter = 7.days

/** What the room the app takes goes to, the most first. */
@Composable
internal fun SpaceUsedDialog(use: StorageUse, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val okLabel = stringResource(DesignR.string.dialog_ok)
    val parts = listOf(
        stringResource(R.string.storage_part_app) to use.appBytes,
        stringResource(R.string.storage_image_cache_used_title) to use.imageCacheBytes,
        stringResource(R.string.storage_database_used_title) to use.libraryBytes,
        stringResource(R.string.artist_pictures_title) to use.artistPicturesBytes,
        stringResource(DownloadR.string.downloads_settings_downloader_title) to use.downloaderBytes,
        stringResource(R.string.storage_part_unfinished) to use.unfinishedDownloadsBytes,
        stringResource(R.string.settings_private_folder) to use.privateFolderBytes,
        stringResource(R.string.storage_part_other) to use.otherBytes,
    ).sortedByDescending { it.second }
    SonaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.storage_used_title),
        icon = SonaIcons.Storage,
        buttons = { actionButton(label = okLabel, onClick = onDismiss) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            parts.forEach { (name, bytes) ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(text = name, modifier = Modifier.weight(1f))
                    Text(text = context.sizeOf(bytes), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Asks which of [downloads], all stopped before their end, to delete - those standing still for long chosen to begin with. */
@Composable
internal fun DeleteUnfinishedDownloadsDialog(downloads: List<UnfinishedDownload>, onDelete: (ids: Set<Long>) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var chosen by remember { mutableStateOf(downloads.old(System.currentTimeMillis())) }
    val cancelLabel = stringResource(DesignR.string.confirmation_dialog_cancel)
    val deleteLabel = stringResource(DesignR.string.action_delete)
    SonaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.storage_delete_unfinished_title),
        icon = SonaIcons.Delete,
        buttons = {
            actionButton(label = cancelLabel, onClick = onDismiss)
            actionButton(label = deleteLabel, onClick = { onDelete(chosen) }, enabled = chosen.isNotEmpty())
        },
    ) {
        Text(stringResource(R.string.storage_delete_unfinished_message))
        downloads.forEach { download ->
            SonaDialogCheckbox(
                label = download.title,
                summary = "${context.sizeOf(download.bytes)} · ${DateUtils.formatDateTime(context, download.fetchedAt, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)}",
                checked = download.id in chosen,
                onCheckedChange = { isChosen -> chosen = if (isChosen) chosen + download.id else chosen - download.id },
            )
        }
    }
}

/** The ids of those of [this] that have stood still since long before [now]. */
internal fun List<UnfinishedDownload>.old(now: Long): Set<Long> =
    filter { now - it.fetchedAt > OldAfter.inWholeMilliseconds }.mapTo(HashSet()) { it.id }

internal fun Context.sizeOf(bytes: Long): String = Formatter.formatShortFileSize(this, bytes)
