package com.lhacenmed.sona.feature.tageditor.artist

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.designsystem.component.CoverArtDefaults
import com.lhacenmed.sona.core.designsystem.component.SonaArtistCover
import com.lhacenmed.sona.core.designsystem.component.SonaIconButton
import com.lhacenmed.sona.core.designsystem.component.sheet.SheetTitle
import com.lhacenmed.sona.core.designsystem.component.sheet.SonaBottomSheet
import com.lhacenmed.sona.core.designsystem.component.sheet.SonaOptionRow
import com.lhacenmed.sona.core.designsystem.component.toast
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.LocalCoverStyle
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.designsystem.theme.buttonPressShapes
import com.lhacenmed.sona.core.model.Artist
import com.lhacenmed.sona.feature.tageditor.R
import kotlinx.coroutines.launch

/** Whose picture is chosen - an artist's, or a channel's: kept by [id], looked for on the web by [name], and drawn from [coverArtUris] now. */
data class PictureOwner(val id: Long, val name: String, val coverArtUris: List<String>, val isChannel: Boolean = false)

/** Choosing the picture [artist] is shown by - see [PictureSheet]. */
@Composable
fun ArtistPictureSheet(artist: Artist, onDismissRequest: () -> Unit, onChanged: () -> Unit = {}) =
    PictureSheet(PictureOwner(artist.id, artist.name, artist.coverArtUris), onDismissRequest, onChanged)

/**
 * Choosing the picture [owner] is shown by: one from the device, or one found on the web - see [ImageSearchSheet] - seen
 * here as the owner's page will show it before it is used. One chosen stays until another is, or the automatic one is
 * asked for back. [onChanged] hears that it was changed.
 */
@Composable
fun PictureSheet(owner: PictureOwner, onDismissRequest: () -> Unit, onChanged: () -> Unit = {}) {
    val viewModel: ArtistPictureViewModel = hiltViewModel()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isChosen by remember(viewModel, owner.id) { viewModel.isChosen(owner.id) }.collectAsStateWithLifecycle(false)
    var isSearching by remember { mutableStateOf(false) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { if (!viewModel.pick(uri)) context.toast(R.string.artist_picture_unreadable) }
    }
    DisposableEffect(viewModel) { onDispose(viewModel::discard) }

    // Seen while it is chosen, even with covers turned off.
    CompositionLocalProvider(LocalCoverStyle provides LocalCoverStyle.current.copy(showsCovers = true)) {
        SonaBottomSheet(
            onDismissRequest = onDismissRequest,
            header = {
                Row(modifier = Modifier.padding(end = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SheetTitle(stringResource(if (owner.isChannel) R.string.channel_picture_title else R.string.artist_picture_title), modifier = Modifier.weight(1f))
                    SonaIconButton(
                        onClick = { isSearching = true },
                        icon = SonaIcons.Language,
                        contentDescription = stringResource(R.string.image_search_title),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(),
                    )
                }
            },
        ) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                SonaArtistCover(
                    coverArtUris = viewModel.picked?.let(::listOf) ?: owner.coverArtUris,
                    seed = owner.id.hashCode(),
                    size = CoverArtDefaults.DetailHeaderSize,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = SonaComponentStyle.ContentHorizontalPadding, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(SonaComponentStyle.ItemSpacing),
            ) {
                FilledTonalButton(
                    onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    shapes = buttonPressShapes(),
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.artist_picture_choose)) }
                Button(
                    onClick = {
                        viewModel.use(owner.id)
                        onChanged()
                        dismiss()
                    },
                    enabled = viewModel.picked != null,
                    shapes = buttonPressShapes(),
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.artist_picture_use)) }
            }
            if (isChosen) {
                SonaOptionRow(
                    label = stringResource(R.string.artist_picture_automatic),
                    icon = SonaIcons.RestartAlt,
                    onClick = {
                        viewModel.useAutomatic(owner)
                        onChanged()
                        dismiss()
                    },
                )
            }
        }
        if (isSearching) ImageSearchSheet(owner.name, onPick = viewModel::pick, onDismissRequest = { isSearching = false })
    }
}
