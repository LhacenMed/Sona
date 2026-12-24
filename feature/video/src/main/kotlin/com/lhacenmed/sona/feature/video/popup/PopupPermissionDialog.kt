package com.lhacenmed.sona.feature.video.popup

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.lhacenmed.sona.core.common.permission.AppPermission
import com.lhacenmed.sona.core.designsystem.component.actionButton
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialog
import com.lhacenmed.sona.core.designsystem.component.permission.rememberPermissionRequest
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.feature.video.R
import com.lhacenmed.sona.core.designsystem.R as DesignR

/** Asks for what a video needs to float over other apps, which Android grants on a page of its own. [onDecline]: turned down for now. */
@Composable
internal fun PopupPermissionDialog(onDecline: () -> Unit, onDismiss: () -> Unit) {
    val request = rememberPermissionRequest(AppPermission.DISPLAY_OVER_APPS) { onDismiss() }
    // Read here rather than inside the group: a group builds its items outside composition.
    val cancelLabel = stringResource(DesignR.string.confirmation_dialog_cancel)
    val allowLabel = stringResource(DesignR.string.action_allow)
    SonaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.video_popup_permission_title),
        icon = SonaIcons.PictureInPicture,
        buttons = {
            actionButton(label = cancelLabel, onClick = onDecline)
            actionButton(label = allowLabel, onClick = request)
        },
    ) { Text(stringResource(R.string.video_popup_permission_message)) }
}
