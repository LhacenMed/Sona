package com.lhacenmed.sona.prompts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.R
import com.lhacenmed.sona.core.datastore.UpdateSettings
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.actionButton
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialog
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.buttonPressShapes
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.feature.feedback.FeedbackScreen
import com.lhacenmed.sona.feature.feedback.R as FeedbackR
import com.lhacenmed.sona.feature.update.ui.StarOnGitHubButton
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/**
 * Raised by one in a release that should thank everyone who updates to it, once more. Left as it is, that release shows nothing -
 * and someone updating past several of them is thanked once.
 */
private const val THANKS_ROUND = 2

/** The app is seen first - and whatever else asks something as it opens is known by then, and goes before this. */
private val ThanksDelay = 1.5.seconds

/**
 * Thanks the user for being here, once for each [THANKS_ROUND]: the first time Sona opens after the update that raised it, with the
 * two ways they can help - a star, and telling us what to make better. Someone who has just installed Sona is not asked. Never
 * while [isHeldBack] by something that matters more.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ThanksPrompt(settings: UpdateSettings, isHeldBack: Boolean) {
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    var isOpen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(isHeldBack) {
        if (settings.thanksRound.value >= THANKS_ROUND) return@LaunchedEffect
        // Android's own record: the two are the same until the app is first updated. A fresh install is settled at once, so a
        // later update never takes it for one.
        val app = context.packageManager.getPackageInfo(context.packageName, 0)
        val isUpdated = app.lastUpdateTime > app.firstInstallTime
        if (isUpdated) {
            if (isHeldBack) return@LaunchedEffect
            delay(ThanksDelay)
        }
        isOpen = isUpdated
        settings.setThanksRound(THANKS_ROUND)
    }
    if (!isOpen) return

    val close = { isOpen = false }
    val closeLabel = stringResource(DesignR.string.fab_menu_close)
    SonaDialog(
        onDismissRequest = close,
        title = stringResource(R.string.thanks_title),
        icon = SonaIcons.Favorite,
        buttons = { actionButton(label = closeLabel, onClick = close) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.thanks_star))
            Text(stringResource(R.string.thanks_feedback))
            Column(modifier = Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StarOnGitHubButton(modifier = Modifier.fillMaxWidth(), onOpened = close)
                OutlinedButton(
                    onClick = {
                        close()
                        navigator.go(FeedbackScreen())
                    },
                    shapes = buttonPressShapes(),
                    contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(SonaIcons.Feedback, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text(stringResource(FeedbackR.string.feedback_title))
                }
            }
        }
    }
}
