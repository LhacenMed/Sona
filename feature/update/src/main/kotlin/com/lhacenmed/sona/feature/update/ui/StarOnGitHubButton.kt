package com.lhacenmed.sona.feature.update.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.buttonPressShapes
import com.lhacenmed.sona.feature.update.R
import com.lhacenmed.sona.feature.update.github.GitHub

/** Opens the project's page to be starred: offered beside what is about the app itself, and in the thanks after an update. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StarOnGitHubButton(modifier: Modifier = Modifier, onOpened: () -> Unit = {}) {
    val uriHandler = LocalUriHandler.current
    FilledTonalButton(
        onClick = { runCatching { uriHandler.openUri(GitHub.REPOSITORY_URL) }.onSuccess { onOpened() } },
        shapes = buttonPressShapes(),
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
        modifier = modifier,
    ) {
        Icon(SonaIcons.Star, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
        Text(stringResource(R.string.update_star))
    }
}
