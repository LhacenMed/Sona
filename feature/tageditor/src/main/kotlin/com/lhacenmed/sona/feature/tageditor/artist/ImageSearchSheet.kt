package com.lhacenmed.sona.feature.tageditor.artist

import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.CoverArtDefaults
import com.lhacenmed.sona.core.designsystem.component.EmptyStateAction
import com.lhacenmed.sona.core.designsystem.component.LeftToRight
import com.lhacenmed.sona.core.designsystem.component.SonaCoverImage
import com.lhacenmed.sona.core.designsystem.component.SonaEmptyState
import com.lhacenmed.sona.core.designsystem.component.SonaIconButton
import com.lhacenmed.sona.core.designsystem.component.shape
import com.lhacenmed.sona.core.designsystem.component.sheet.SonaColumnBottomSheet
import com.lhacenmed.sona.core.designsystem.component.toast
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.ContainerEdge
import com.lhacenmed.sona.core.designsystem.theme.LocalCoverStyle
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.designsystem.theme.buttonPressShapes
import com.lhacenmed.sona.feature.tageditor.R
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val COLUMNS = 3

/** How many pictures from the end the next ones are asked for, so they are there before the end is. */
private const val READ_AHEAD = 45

/**
 * Pictures for [query], which can be changed here: Google Images' results, read from its pages in a browser - see
 * [ImageResults] - and laid out as a grid, each with its size, with more added as its end nears. A tap hands one to [onPick],
 * which answers how it was loaded; the sheet closes once one was.
 */
@Composable
internal fun ImageSearchSheet(query: String, onPick: suspend (FoundImage) -> PickedImage, onDismissRequest: () -> Unit) {
    val focusManager = LocalFocusManager.current
    val text = rememberTextFieldState(query)
    var searched by remember { mutableStateOf(query) }
    // Searching again for the same words asks again.
    var attempt by remember { mutableIntStateOf(0) }
    val search = {
        if (text.text.isNotBlank()) {
            focusManager.clearFocus()
            searched = text.text.trim().toString()
            attempt++
        }
    }

    SonaColumnBottomSheet(title = stringResource(R.string.image_search_title), onDismissRequest = onDismissRequest) { sheet ->
        OutlinedTextField(
            state = text,
            label = { Text(stringResource(DesignR.string.top_bar_search_hint)) },
            trailingIcon = {
                SonaIconButton(
                    onClick = search,
                    icon = SonaIcons.Search,
                    contentDescription = stringResource(DesignR.string.top_bar_search_hint),
                    edge = ContainerEdge.End,
                )
            },
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onKeyboardAction = { search() },
            modifier = Modifier.fillMaxWidth().padding(horizontal = SonaComponentStyle.ContentHorizontalPadding),
        )
        Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 16.dp)) {
            // Everything of one search ends with it: its browser, its place in the grid, a picture still loading.
            key(attempt) { Results(searched, onPick, onPicked = sheet::dismiss) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Results(query: String, onPick: suspend (FoundImage) -> PickedImage, onPicked: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val results = remember { ImageResults(context, query) }
    val gridState = rememberLazyGridState()
    var loading by remember { mutableStateOf<FoundImage?>(null) }

    LaunchedEffect(results) {
        while (results.state != ResultsState.ENDED) {
            snapshotFlow { results.state == ResultsState.LOADING || results.state == ResultsState.MORE && gridState.isNearEndOf(results.images) }.first { it }
            results.readNext()
        }
    }

    results.browser?.let { browser ->
        key(browser) {
            AndroidView(
                factory = { browser },
                onRelease = WebView::destroy,
                // Under the results, it is not there for a screen reader.
                modifier = if (results.isAsking) Modifier.fillMaxSize() else Modifier.fillMaxSize().clearAndSetSemantics {},
            )
        }
    }
    if (results.isAsking) return
    // A surface, so no touch goes through to the page.
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxSize()) {
        when {
            results.images.isNotEmpty() -> ImageGrid(
                results = results,
                state = gridState,
                loading = loading,
                onClick = { image ->
                    loading = image
                    scope.launch {
                        val picked = onPick(image)
                        loading = null
                        when (picked) {
                            PickedImage.FULL -> Unit
                            PickedImage.SMALL -> context.toast(R.string.image_search_small_copy)
                            PickedImage.UNREADABLE -> context.toast(R.string.artist_picture_unreadable)
                        }
                        if (picked != PickedImage.UNREADABLE) onPicked()
                    }
                },
            )
            results.state == ResultsState.FAILED -> SonaEmptyState(
                title = stringResource(R.string.image_search_failed),
                message = stringResource(R.string.image_search_failed_message),
                action = EmptyStateAction(stringResource(DesignR.string.action_retry), SonaIcons.Refresh, results::retry),
            )
            else -> Box(contentAlignment = Alignment.Center) { LoadingIndicator() }
        }
    }
}

private fun LazyGridState.isNearEndOf(images: List<FoundImage>): Boolean =
    layoutInfo.visibleItemsInfo.lastOrNull()?.let { it.index >= images.size - READ_AHEAD } == true

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImageGrid(results: ImageResults, state: LazyGridState, loading: FoundImage?, onClick: (FoundImage) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(COLUMNS),
        state = state,
        contentPadding = PaddingValues(
            start = SonaComponentStyle.ContentHorizontalPadding,
            end = SonaComponentStyle.ContentHorizontalPadding,
            bottom = 16.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(SonaComponentStyle.ItemSpacing),
        verticalArrangement = Arrangement.spacedBy(SonaComponentStyle.ItemSpacing),
    ) {
        items(results.images, key = { it.url }) { image ->
            val shape = LocalCoverStyle.current.shape(CoverArtDefaults.ListCornerRadius)
            Box(
                modifier = Modifier
                    .aspectRatio(1f)
                    .clip(shape)
                    .clickable(enabled = loading == null, role = Role.Button) { onClick(image) },
            ) {
                SonaCoverImage(
                    coverArtUri = image.thumbnailUrl,
                    contentDescription = null,
                    cornerRadius = CoverArtDefaults.ListCornerRadius,
                    modifier = Modifier.fillMaxSize(),
                )
                LeftToRight {
                    Text(
                        text = stringResource(R.string.image_search_size, image.width, image.height),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(4.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.small)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
                if (image == loading) LoadingIndicator(modifier = Modifier.align(Alignment.Center))
            }
        }
        if (results.state == ResultsState.LOADING || results.state == ResultsState.FAILED) {
            item(key = "more", span = { GridItemSpan(maxLineSpan) }) {
                Box(modifier = Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    if (results.state == ResultsState.LOADING) {
                        LoadingIndicator()
                    } else {
                        FilledTonalButton(onClick = results::retry, shapes = buttonPressShapes()) { Text(stringResource(DesignR.string.action_retry)) }
                    }
                }
            }
        }
    }
}
