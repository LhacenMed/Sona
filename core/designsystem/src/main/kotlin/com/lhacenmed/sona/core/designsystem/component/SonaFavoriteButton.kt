package com.lhacenmed.sona.core.designsystem.component

import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.lhacenmed.sona.core.designsystem.R
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.theme.iconButtonPressShapes

/** Whether something is in Favorites, and what puts it in or takes it out - what a [SonaFavoriteButton] shows. */
@Immutable
class FavoriteToggle(
    val isFavorite: Boolean,
    val onToggle: () -> Unit,
)

/**
 * The heart that favorites whatever a header shows - a detail screen's, an options sheet's: its [FavoriteGlyph] filling in
 * the primary colour while it is in Favorites, outlined while it is not. A press flips it in place.
 */
@Composable
fun SonaFavoriteButton(favorite: FavoriteToggle, modifier: Modifier = Modifier) {
    val label = favoriteLabel(favorite.isFavorite)
    IconButton(
        onClick = favorite.onToggle,
        shapes = iconButtonPressShapes(),
        modifier = modifier.tooltip(label),
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = if (favorite.isFavorite) MaterialTheme.colorScheme.primary else LocalContentColor.current,
        ),
    ) {
        FavoriteGlyph(favorite.isFavorite, label, Modifier.size(24.dp))
    }
}

/** What a favorite button says it does: add while [isFavorite] is not, remove while it is - the one wording every heart uses. */
@Composable
fun favoriteLabel(isFavorite: Boolean): String = stringResource(if (isFavorite) R.string.favorite_remove else R.string.favorite_add)
