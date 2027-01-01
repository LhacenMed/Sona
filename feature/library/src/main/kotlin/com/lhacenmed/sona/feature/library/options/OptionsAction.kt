package com.lhacenmed.sona.feature.library.options

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.feature.tageditor.R as TagEditorR

/**
 * Every row an options sheet can offer, icon and label together - Auxio's `action_*` menu items.
 *
 * [IN_SHUFFLE] opens the sheet's own page of [PLAY_MORE], [PLAY_LESS] and [KEEP_OUT_OF_SHUFFLE] or [LET_INTO_SHUFFLE],
 * named there under it as how often shuffle plays the song. [ADD_TRACKS], [ADD_COLLECTIONS], [EXCLUDE] and [REMOVE_FROM_PLAYLIST] are
 * Sona's own, with no Auxio glyph to draw, so they draw the Material glyphs the playlist's menu and the
 * selection bar already use.
 *
 * [MOVE_TO_FOLDER] puts playlists in a folder of theirs; [MOVE_FILES] moves tracks' files to another on the device.
 * [DELETE] deletes a playlist, and never a file; [DELETE_FROM_DEVICE] deletes tracks' files - Fossify's delete. Both read
 * Delete: no sheet offers the two together, and each confirms what it deletes before it does.
 * Which [OptionsAction]s a sheet shows, and in what order, is [OptionsTarget]'s
 * to decide - this only says what each one looks like once chosen.
 */
enum class OptionsAction(val icon: ImageVector, @StringRes val labelRes: Int) {
    PLAY(SonaIcons.Play, DesignR.string.action_play),
    SHUFFLE(SonaIcons.Shuffle, DesignR.string.action_shuffle),
    PLAY_NEXT(SonaIcons.PlayNext, R.string.options_play_next),
    QUEUE_ADD(SonaIcons.QueueAdd, R.string.options_queue_add),
    PLAYLIST_ADD(SonaIcons.PlaylistAdd, R.string.options_playlist_add),
    ARTIST_DETAILS(SonaIcons.GoToArtist, R.string.options_artist_details),
    CHANNEL_DETAILS(SonaIcons.GoToArtist, DesignR.string.options_channel_details),
    ALBUM_DETAILS(SonaIcons.GoToAlbum, R.string.options_album_details),
    SONG_PROPERTIES(SonaIcons.Details, R.string.options_song_properties),
    EDIT_TAGS(SonaIcons.EditNote, R.string.options_edit_tags),
    ARTIST_PICTURE(SonaIcons.Image, TagEditorR.string.artist_picture_title),
    AUTO_TAG(SonaIcons.AutoFixHigh, R.string.options_auto_tag),
    MARK_WATCHED(SonaIcons.Visibility, R.string.options_mark_watched),
    MARK_UNWATCHED(SonaIcons.VisibilityOff, R.string.options_mark_unwatched),
    BROWSE_FOLDER(SonaIcons.FolderOpen, R.string.options_browse_folder),
    ADD_TRACKS(SonaIcons.PlaylistAdd, R.string.options_add_tracks),
    ADD_COLLECTIONS(SonaIcons.LibraryAdd, R.string.options_add_collections),
    EDIT(SonaIcons.Edit, R.string.options_edit),
    PIN(SonaIcons.PushPin, R.string.options_pin),
    UNPIN(SonaIcons.PushPin, R.string.options_unpin),
    MOVE_TO_FOLDER(SonaIcons.Folder, R.string.options_move_to_folder),
    GROUP(SonaIcons.Playlist, R.string.options_group),
    UNGROUP(SonaIcons.Playlist, R.string.options_ungroup),
    IMPORT(SonaIcons.Import, R.string.options_import),
    EXPORT(SonaIcons.Export, R.string.options_export),
    DELETE(SonaIcons.Delete, DesignR.string.action_delete),
    REMOVE_FROM_PLAYLIST(SonaIcons.RemoveCircleOutline, R.string.options_remove_from_playlist),
    REMOVE_FROM_RECENTLY_PLAYED(SonaIcons.RemoveCircleOutline, R.string.options_remove_from_recently_played),
    REMOVE_FROM_MOST_PLAYED(SonaIcons.RemoveCircleOutline, R.string.options_remove_from_most_played),
    ADD_TO_PRIVATE(SonaIcons.Lock, R.string.options_add_to_private),
    MOVE_FILES(SonaIcons.MoveFiles, R.string.options_move_files),
    DELETE_FROM_DEVICE(SonaIcons.Delete, DesignR.string.action_delete),
    EXCLUDE(SonaIcons.Block, R.string.options_exclude),
    SHARE(SonaIcons.Share, DesignR.string.action_share),
    IN_SHUFFLE(SonaIcons.Shuffle, R.string.options_in_shuffle),
    PLAY_MORE(SonaIcons.ThumbUp, R.string.options_play_more),
    PLAY_LESS(SonaIcons.ThumbDown, R.string.options_play_less),
    KEEP_OUT_OF_SHUFFLE(SonaIcons.Block, R.string.options_keep_out_of_shuffle),
    LET_INTO_SHUFFLE(SonaIcons.Shuffle, R.string.options_let_into_shuffle),
}

/** What [this] action is called, as every sheet, menu and bar names it. */
val OptionsAction.label: String
    @Composable get() = stringResource(labelRes)
