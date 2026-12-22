package com.lhacenmed.sona.feature.video.panel.chapters

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.SonaNumberStepper
import com.lhacenmed.sona.core.designsystem.component.actionButton
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaConfirmationDialog
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialog
import com.lhacenmed.sona.core.designsystem.component.dialog.namedOrCounted
import com.lhacenmed.sona.core.designsystem.component.toast
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.player.formatPlaybackTime
import com.lhacenmed.sona.core.designsystem.theme.buttonPressShapes
import com.lhacenmed.sona.core.model.VideoChapter
import com.lhacenmed.sona.core.model.withChapter
import com.lhacenmed.sona.core.model.withoutChapters
import com.lhacenmed.sona.feature.video.R

/** The time's room in the stepper, an hour's and more, so its buttons never move as it changes. */
private val TimeWidth = 112.dp

/** What is asked of the video's chapters, and answered by a dialog - see [ChapterDialogs]. */
internal sealed interface ChapterRequest {
    /** One more, where the video is. */
    data object Add : ChapterRequest
    data class Edit(val chapter: VideoChapter) : ChapterRequest
    data class Delete(val chapters: Set<VideoChapter>) : ChapterRequest
}

/** The dialog [request] opens on [chapters], those of a video [durationMs] long: what they are to be is [onChange]'s, which tells whether they were saved. */
@Composable
internal fun ChapterDialogs(
    request: ChapterRequest,
    chapters: List<VideoChapter>,
    durationMs: Long,
    currentPositionMs: () -> Long,
    onChange: (List<VideoChapter>, onFinished: (saved: Boolean) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    when (request) {
        ChapterRequest.Add -> ChapterDialog(null, chapters, durationMs, currentPositionMs, onChange, onDismiss)
        is ChapterRequest.Edit -> ChapterDialog(request.chapter, chapters, durationMs, currentPositionMs, onChange, onDismiss)
        is ChapterRequest.Delete -> {
            val deleted = request.chapters
            val names = chapters.indices.filter { chapters[it] in deleted }.map { chapterName(chapters, it) }
            SonaConfirmationDialog(
                title = if (deleted.size == 1) stringResource(R.string.video_chapter_delete) else pluralStringResource(R.plurals.video_chapters_delete, deleted.size, deleted.size),
                icon = SonaIcons.Delete,
                message = stringResource(R.string.video_chapters_delete_message, namedOrCounted(names, R.plurals.video_chapters_count)),
                confirmLabel = stringResource(DesignR.string.action_delete),
                successMessage = if (deleted.size == 1) stringResource(R.string.video_chapter_deleted) else pluralStringResource(R.plurals.video_chapters_deleted, deleted.size, deleted.size),
                failureMessage = stringResource(R.string.video_chapters_failed),
                onDismiss = onDismiss,
                operation = { onFinished -> onChange(chapters.withoutChapters(deleted), onFinished) },
            )
        }
    }
}

/**
 * A chapter's name, which it may go without, and where it starts - [chapter]'s, or a new one's, where the video is. The first
 * always starts with the video. The video goes on behind it, so its place is taken again as it comes by.
 */
@Composable
private fun ChapterDialog(
    chapter: VideoChapter?,
    chapters: List<VideoChapter>,
    durationMs: Long,
    currentPositionMs: () -> Long,
    onChange: (List<VideoChapter>, onFinished: (saved: Boolean) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    // Within its first second, a chapter is from the beginning: nothing worth a chapter comes before it.
    val current = { currentPositionMs().takeIf { it >= 1_000L } ?: 0L }
    val name = rememberTextFieldState(chapter?.title.orEmpty())
    var startMs by rememberSaveable { mutableLongStateOf(chapter?.startMs ?: current()) }
    val written = VideoChapter(startMs, name.text.trim().toString())
    val changed = chapters.withChapter(written, replaced = chapter)
    // Two the same second apart from each other by nothing the user could see.
    val isTaken = chapters.any { it != chapter && it.startMs / 1_000 == startMs / 1_000 }
    val canSave = !isTaken && changed != chapters
    val failedMessage = stringResource(R.string.video_chapters_failed)
    val save = {
        onChange(changed) { saved -> if (!saved) context.toast(failedMessage) }
        onDismiss()
    }
    val cancelLabel = stringResource(DesignR.string.confirmation_dialog_cancel)
    val saveLabel = stringResource(if (chapter == null) DesignR.string.action_add else DesignR.string.settings_dialog_save)
    SonaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(if (chapter == null) R.string.video_chapter_add else R.string.video_chapter_edit),
        icon = if (chapter == null) SonaIcons.Add else SonaIcons.Edit,
        buttons = {
            actionButton(label = cancelLabel, onClick = onDismiss)
            actionButton(label = saveLabel, onClick = save, enabled = canSave)
        },
    ) {
        OutlinedTextField(
            state = name,
            label = { Text(stringResource(DesignR.string.sort_name)) },
            placeholder = { Text(stringResource(R.string.video_chapter_unnamed, changed.indexOf(written).coerceAtLeast(0) + 1)) },
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            onKeyboardAction = { if (canSave) save() },
            modifier = Modifier.fillMaxWidth(),
        )
        if (chapter == null || chapter != chapters.firstOrNull()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            ) {
                val startsAt = stringResource(R.string.video_chapter_start)
                Text(startsAt, style = MaterialTheme.typography.labelLarge)
                SonaNumberStepper(
                    value = (startMs / 1_000).toInt(),
                    onValueChange = { startMs = it * 1_000L },
                    range = 0..((durationMs - 1) / 1_000).toInt().coerceAtLeast(0),
                    label = startsAt,
                    numberWidth = TimeWidth,
                    formatValue = { formatPlaybackTime(it * 1_000L) },
                )
                if (isTaken) {
                    Text(stringResource(R.string.video_chapter_start_taken), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { startMs = current() }, shapes = buttonPressShapes()) { Text(stringResource(R.string.video_chapter_start_now)) }
            }
        }
    }
}
