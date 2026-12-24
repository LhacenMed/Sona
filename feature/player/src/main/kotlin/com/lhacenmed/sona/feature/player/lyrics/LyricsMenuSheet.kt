package com.lhacenmed.sona.feature.player.lyrics

import com.lhacenmed.sona.core.model.byline
import com.lhacenmed.sona.feature.player.R
import com.lhacenmed.sona.feature.player.title
import com.lhacenmed.sona.core.designsystem.component.FavoriteToggle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.CoverArtDefaults
import com.lhacenmed.sona.core.designsystem.component.SonaCoverArt
import com.lhacenmed.sona.core.designsystem.component.dialog.TranslateDialog
import com.lhacenmed.sona.core.designsystem.component.sheet.SonaBottomSheet
import com.lhacenmed.sona.core.designsystem.component.sheet.SonaOptionRow
import com.lhacenmed.sona.core.designsystem.component.sheet.SonaOptionsSheetHeader
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.component.SonaSwitch

/**
 * The open lyrics' overflow menu: first what the player puts away while its lyrics are open - the favourite,
 * the queue and the sleep timer - then ArchiveTune's `LyricsMenu` without the actions that go online - editing
 * the lyrics, nudging their timing, showing or hiding the player controls beneath them, and the lyrics' settings - laid out as
 * every options sheet in the app is: the track's cover, what the menu is for, its name and artist, then its
 * options.
 *
 * Editing opens the lyrics editor - [onEditLyrics] - and is done with the menu; translating asks which language into
 * first - [onTranslateLyrics]. As with every options sheet, an
 * option that opens a dialog takes the sheet out of sight, and the menu is done once the dialog is; the switch
 * changes in place. The menu is about the track it opened for: should another start playing meanwhile, it
 * closes, rather than edit or retime lyrics that are no longer the ones on screen.
 */
@Composable
internal fun LyricsMenuSheet(
    track: Track,
    isFavorite: Boolean,
    /** Null for a track that cannot be a favourite, which leaves Favourite out. */
    onToggleFavorite: (() -> Unit)?,
    onOpenQueue: () -> Unit,
    onSleepTimerClick: () -> Unit,
    lyricsSyncOffset: Int,
    onLyricsSyncOffsetChange: (Int) -> Unit,
    showPlayerControls: Boolean,
    onShowPlayerControlsChange: (Boolean) -> Unit,
    /** Opens the lyrics' settings, over the lyrics - which are as they are set the moment it closes. */
    onOpenLyricsSettings: () -> Unit,
    /** Null for lyrics the editor cannot open - a Private Folder item's - which leaves Edit out. */
    onEditLyrics: (() -> Unit)?,
    /** Null where there are none, or they may not be sent out - a Private Folder item's - which leaves Translate out. */
    onTranslateLyrics: ((language: String) -> Unit)?,
    /** Null where the lyrics have no translation, which leaves Remove translation out. */
    onRemoveTranslation: (() -> Unit)?,
    onDismissRequest: () -> Unit,
) {
    val openedForTrackId = rememberSaveable { track.id }
    if (track.id != openedForTrackId) {
        LaunchedEffect(Unit) { onDismissRequest() }
        return
    }
    var isSettingSyncOffset by rememberSaveable { mutableStateOf(false) }
    var isPickingLanguage by rememberSaveable { mutableStateOf(false) }

    if (isPickingLanguage && onTranslateLyrics != null) {
        TranslateDialog(onTranslate = onTranslateLyrics, onDismiss = onDismissRequest)
    } else if (!isSettingSyncOffset) {
        SonaBottomSheet(
            onDismissRequest = onDismissRequest,
            header = {
                SonaOptionsSheetHeader(
                    cover = { SonaCoverArt(coverArtUri = track.coverArtUri, contentDescription = null, size = CoverArtDefaults.OptionsHeaderSize) },
                    type = stringResource(R.string.player_lyrics),
                    name = track.title,
                    info = track.byline,
                    favorite = onToggleFavorite?.let { toggle -> FavoriteToggle(isFavorite, toggle) },
                )
            },
        ) {
            SonaOptionRow(
                label = stringResource(R.string.player_queue),
                icon = SonaIcons.QueueMusic,
                onClick = {
                    onOpenQueue()
                    onDismissRequest()
                },
            )
            SonaOptionRow(
                label = stringResource(R.string.player_sleep_timer),
                icon = SonaIcons.Bedtime,
                onClick = {
                    onSleepTimerClick()
                    onDismissRequest()
                },
            )
            if (onEditLyrics != null) {
                SonaOptionRow(
                    label = stringResource(R.string.player_edit),
                    icon = SonaIcons.Edit,
                    onClick = {
                        onEditLyrics()
                        onDismissRequest()
                    },
                )
            }
            if (onTranslateLyrics != null) {
                SonaOptionRow(
                    label = stringResource(DesignR.string.action_translate),
                    icon = SonaIcons.Translate,
                    onClick = { isPickingLanguage = true },
                )
            }
            if (onRemoveTranslation != null) {
                SonaOptionRow(
                    label = stringResource(R.string.player_remove_translation),
                    icon = SonaIcons.RemoveCircleOutline,
                    onClick = {
                        onRemoveTranslation()
                        onDismissRequest()
                    },
                )
            }
            SonaOptionRow(
                label = stringResource(R.string.player_lyrics_sync_offset),
                icon = SonaIcons.Speed,
                detail = formatLyricsSyncOffset(lyricsSyncOffset),
                onClick = { isSettingSyncOffset = true },
            )
            SonaOptionRow(
                label = stringResource(R.string.player_show_lyrics_player_controls),
                icon = SonaIcons.PlayCircle,
                trailingContent = { SonaSwitch(checked = showPlayerControls, onCheckedChange = onShowPlayerControlsChange) },
                onClick = { onShowPlayerControlsChange(!showPlayerControls) },
            )
            SonaOptionRow(
                label = stringResource(R.string.player_lyrics_settings),
                icon = SonaIcons.Settings,
                onClick = {
                    onOpenLyricsSettings()
                    onDismissRequest()
                },
            )
        }
    } else {
        LyricsSyncOffsetDialog(
            lyricsSyncOffset = lyricsSyncOffset,
            onDismiss = onDismissRequest,
            onConfirm = {
                onLyricsSyncOffsetChange(it)
                onDismissRequest()
            },
        )
    }
}
