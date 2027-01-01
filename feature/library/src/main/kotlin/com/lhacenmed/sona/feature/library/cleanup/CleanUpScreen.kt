package com.lhacenmed.sona.feature.library.cleanup

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.common.format.formatFileSize
import com.lhacenmed.sona.core.data.duplicates.CopySearch
import com.lhacenmed.sona.core.data.duplicates.CopySearchStep
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.SonaTopAppBar
import com.lhacenmed.sona.core.designsystem.component.fastscroll.FastScroller
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.designsystem.theme.buttonPressShapes
import com.lhacenmed.sona.core.model.CopyGroup
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.Screen
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.core.designsystem.R as DesignR

/** How faint Material draws what cannot be pressed. */
private const val DISABLED_ALPHA = 0.38f

private val ProgressWidth = 240.dp

/** What of these copies could go: all of each group but the best. */
internal val List<CopyGroup>.spare: List<Track> get() = flatMap { it.tracks.drop(1) }

/**
 * What can be cleaned up, by how sure it is: the same file kept twice, one recording kept as several files, and songs that may be
 * recordings. Nothing goes from here: each opens its own list, where what goes is chosen.
 */
data object CleanUpScreen : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.current
        val viewModel: CleanUpViewModel = hiltViewModel()
        val search by viewModel.search.collectAsStateWithLifecycle()
        val doubtful by viewModel.doubtful.collectAsStateWithLifecycle()
        val scrollState = rememberScrollState()

        Column(modifier = Modifier.fillMaxSize()) {
            SonaTopAppBar(title = stringResource(R.string.clean_up_title), onNavigateBack = navigator::back)
            FastScroller(scrollState, Modifier.fillMaxSize()) { overscrollEffect ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState, overscrollEffect = overscrollEffect)
                        .padding(bottom = LocalBottomContentPadding.current),
                ) {
                    CleanUpOverview(
                        search = search,
                        doubtful = doubtful.orEmpty(),
                        onLook = viewModel::look,
                        onStop = viewModel::stopLooking,
                        onOpenCopies = { navigator.go(CopiesScreen(it)) },
                        onOpenDoubtful = { navigator.go(DoubtfulRecordingsScreen) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun CleanUpOverview(
    search: CopySearch,
    doubtful: List<Track>,
    onLook: () -> Unit,
    onStop: () -> Unit,
    onOpenCopies: (isExact: Boolean) -> Unit,
    onOpenDoubtful: () -> Unit,
) {
    val (exact, likely) = search.groups.partition(CopyGroup::isExact)
    val isOver = search.step == CopySearchStep.DONE
    Column(
        modifier = Modifier.fillMaxWidth().animateContentSize().padding(horizontal = SonaComponentStyle.ContentHorizontalPadding, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (isOver) SearchResult(search) else SearchProgress(search, onLook, onStop)
    }
    Column(
        modifier = Modifier.padding(horizontal = SonaComponentStyle.ContentHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(SonaComponentStyle.ItemSpacing),
    ) {
        FoundRow(SonaIcons.ContentCopy, stringResource(R.string.clean_up_exact), exact.spare, isLooking = search.step == CopySearchStep.SAME_FILES) { onOpenCopies(true) }
        FoundRow(SonaIcons.GraphicEq, stringResource(R.string.clean_up_likely), likely.spare, isLooking = !isOver) { onOpenCopies(false) }
        FoundRow(SonaIcons.Recording, stringResource(R.string.clean_up_doubtful), doubtful, isLooking = false, onOpenDoubtful)
    }
    Text(
        text = stringResource(if (search.isLooking) R.string.clean_up_background_note else R.string.clean_up_note),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = SonaComponentStyle.ContentHorizontalPadding, vertical = 16.dp),
    )
}

/** How far the search is, what it is at now and how long it still takes - with the way to stop it, or to go on from where it was. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchProgress(search: CopySearch, onLook: () -> Unit, onStop: () -> Unit) {
    val context = LocalContext.current
    Text(text = stringResource(R.string.clean_up_percent, search.percent), style = MaterialTheme.typography.displayMediumEmphasized)
    StatusText(if (search.isLooking) listOfNotNull(search.stepText(context), search.timeLeftText(context)).joinToString(" · ") else stringResource(R.string.clean_up_stopped, search.done, search.total))
    val barModifier = Modifier.padding(vertical = 16.dp).width(ProgressWidth)
    if (search.total == 0 && search.isLooking) {
        LinearWavyProgressIndicator(modifier = barModifier)
    } else {
        // Its waves go on to the very end - by default they flatten as it nears it, and the last files would look stuck.
        LinearWavyProgressIndicator(
            progress = { if (search.total == 0) 0f else search.done / search.total.toFloat() },
            amplitude = { if (search.isLooking) 1f else 0f },
            modifier = barModifier,
        )
    }
    if (search.isLooking) {
        // Always there, so that nothing below it moves as the files go by.
        Text(
            text = search.current?.let { stringResource(R.string.clean_up_checking, it.title) }.orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    FilledTonalButton(onClick = if (search.isLooking) onStop else onLook, shapes = buttonPressShapes(), modifier = Modifier.padding(top = 8.dp)) {
        Text(stringResource(if (search.isLooking) DesignR.string.action_stop else DesignR.string.action_continue))
    }
}

/** What the search came to: the room its copies take, and what it could not read. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchResult(search: CopySearch) {
    val freedBytes = search.groups.spare.sumOf { it.sizeBytes }
    AnimatedContent(targetState = formatFileSize(freedBytes), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "freedBytes") { size ->
        Text(text = size, style = MaterialTheme.typography.displayMediumEmphasized)
    }
    StatusText(stringResource(if (freedBytes > 0) R.string.clean_up_can_free else R.string.clean_up_no_copies))
    if (search.unreadCount > 0) StatusText(pluralStringResource(R.plurals.clean_up_unread, search.unreadCount, search.unreadCount))
}

@Composable
private fun StatusText(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}

/** One kind of what can go: how many [files] of it there are and the room they take - opening them, while there are any. */
@Composable
private fun FoundRow(icon: ImageVector, label: String, files: List<Track>, isLooking: Boolean, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onOpen, enabled = files.isNotEmpty(), shape = MaterialTheme.shapes.large, color = scheme.surfaceContainer) {
        Row(
            modifier = Modifier.fillMaxWidth().alpha(if (files.isEmpty()) DISABLED_ALPHA else 1f).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(shape = MaterialTheme.shapes.medium, color = scheme.secondaryContainer) { Icon(icon, contentDescription = null, modifier = Modifier.padding(12.dp)) }
            Column(modifier = Modifier.weight(1f)) {
                Text(text = label, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = if (files.isEmpty()) {
                        stringResource(if (isLooking) R.string.clean_up_looking else R.string.clean_up_none)
                    } else {
                        pluralStringResource(R.plurals.clean_up_files, files.size, files.size, formatFileSize(files.sumOf { it.sizeBytes }))
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
            Icon(SonaIcons.KeyboardArrowRight, contentDescription = null, tint = scheme.onSurfaceVariant)
        }
    }
}
