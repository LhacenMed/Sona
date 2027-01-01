package com.lhacenmed.sona.feature.settings.screen

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.lhacenmed.sona.core.common.permission.AppPermission
import com.lhacenmed.sona.core.designsystem.component.permission.rememberPermissionRequest
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.model.ContinueWatchingChoice
import com.lhacenmed.sona.core.model.PlaybackSpeed
import com.lhacenmed.sona.core.datastore.SubtitleBackdrop
import com.lhacenmed.sona.core.datastore.SubtitleFont
import com.lhacenmed.sona.core.datastore.SubtitlePosition
import com.lhacenmed.sona.core.datastore.SubtitleTextSize
import com.lhacenmed.sona.core.datastore.VideoSettings
import com.lhacenmed.sona.core.designsystem.theme.CustomFontLoader
import com.lhacenmed.sona.core.model.VideoPopupStyle
import com.lhacenmed.sona.feature.settings.R
import com.lhacenmed.sona.feature.settings.appearance.pickCustomFont
import com.lhacenmed.sona.core.designsystem.component.section.FoldingColumn
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsChoiceItem
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsNavigationItem
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsSliderItem
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsSwitchItem

/**
 * The video player's look - how it shows a video, and its subtitles: in Appearance, under the music player's, so each
 * player's look is in one place.
 */
@Composable
internal fun VideoPlayerAppearanceRows() {
    val viewModel: VideoSettingsViewModel = hiltViewModel()
    val keepAspect by viewModel.keepAspect.collectAsStateWithLifecycle()
    val showClock by viewModel.showClock.collectAsStateWithLifecycle()
    val showProgressLine by viewModel.showProgressLine.collectAsStateWithLifecycle()
    val subtitleCustomization by viewModel.subtitleCustomization.collectAsStateWithLifecycle()
    val subtitleTextSize by viewModel.subtitleTextSize.collectAsStateWithLifecycle()
    val subtitleBackdrop by viewModel.subtitleBackdrop.collectAsStateWithLifecycle()
    val subtitlePosition by viewModel.subtitlePosition.collectAsStateWithLifecycle()
    val subtitleFont by viewModel.subtitleFont.collectAsStateWithLifecycle()
    val subtitleCustomFont by viewModel.subtitleCustomFont.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val subtitleFontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pickCustomFont(context, uri, previousUri = subtitleCustomFont?.uri)?.let(viewModel::setSubtitleCustomFont)
    }
    val pickSubtitleFont = { subtitleFontPicker.launch(CustomFontLoader.supportedMimeTypes) }

    SettingsSwitchItem(
        title = stringResource(R.string.video_keep_aspect_title),
        summary = stringResource(R.string.video_keep_aspect_summary),
        checked = keepAspect,
        onCheckedChange = viewModel::setKeepAspect,
        icon = SonaIcons.AspectFit,
    )
    SettingsSwitchItem(
        title = stringResource(R.string.video_show_clock_title),
        summary = stringResource(R.string.video_show_clock_summary),
        checked = showClock,
        onCheckedChange = viewModel::setShowClock,
        icon = SonaIcons.Schedule,
    )
    SettingsSwitchItem(
        title = stringResource(R.string.video_show_progress_line_title),
        summary = stringResource(R.string.video_show_clock_summary),
        checked = showProgressLine,
        onCheckedChange = viewModel::setShowProgressLine,
        icon = SonaIcons.LinearScale,
    )
    SettingsSwitchItem(
        title = stringResource(R.string.video_subtitle_customization_title),
        summary = stringResource(R.string.video_subtitle_customization_summary),
        checked = subtitleCustomization,
        onCheckedChange = viewModel::setSubtitleCustomization,
        icon = SonaIcons.Subtitles,
    )
    FoldingColumn(visible = subtitleCustomization) {
        SettingsChoiceItem(
            title = stringResource(R.string.video_subtitle_text_size_title),
            options = SubtitleTextSize.entries.map { it.label() },
            selectedIndex = subtitleTextSize.ordinal,
            onSelect = { viewModel.setSubtitleTextSize(SubtitleTextSize.entries[it]) },
            icon = SonaIcons.FormatSize,
        )
        SettingsChoiceItem(
            title = stringResource(R.string.video_subtitle_backdrop_title),
            options = SubtitleBackdrop.entries.map { it.label() },
            selectedIndex = subtitleBackdrop.ordinal,
            onSelect = { viewModel.setSubtitleBackdrop(SubtitleBackdrop.entries[it]) },
            icon = SonaIcons.ClosedCaption,
        )
        SettingsChoiceItem(
            title = stringResource(R.string.video_subtitle_position_title),
            options = SubtitlePosition.entries.map { it.label() },
            selectedIndex = subtitlePosition.ordinal,
            onSelect = { viewModel.setSubtitlePosition(SubtitlePosition.entries[it]) },
            icon = SonaIcons.VerticalAlignBottom,
        )
        SettingsChoiceItem(
            title = stringResource(R.string.video_subtitle_font_title),
            options = SubtitleFont.entries.map { it.label() },
            selectedIndex = subtitleFont.ordinal,
            onSelect = { index ->
                val font = SubtitleFont.entries[index]
                // The custom font becomes the font once one is picked, so it is never custom without one.
                if (font == SubtitleFont.CUSTOM && subtitleCustomFont == null) pickSubtitleFont() else viewModel.setSubtitleFont(font)
            },
            icon = SonaIcons.Title,
        )
        FoldingColumn(visible = subtitleFont == SubtitleFont.CUSTOM) {
            SettingsNavigationItem(
                title = stringResource(R.string.video_subtitle_custom_font_title),
                summary = subtitleCustomFont?.name?.ifBlank { null } ?: stringResource(R.string.custom_font_summary),
                onClick = pickSubtitleFont,
                icon = SonaIcons.FileOpen,
            )
        }
    }
}

/** What a video does as it starts and as Sona is left: in Playback, beside what songs do. */
@Composable
internal fun VideoPlaybackRows() {
    val viewModel: VideoSettingsViewModel = hiltViewModel()
    val resume by viewModel.resume.collectAsStateWithLifecycle()
    val continueWatching by viewModel.continueWatching.collectAsStateWithLifecycle()
    val rotateToFit by viewModel.rotateToFit.collectAsStateWithLifecycle()
    val autoPopup by viewModel.autoPopup.collectAsStateWithLifecycle()
    val popupStyle by viewModel.popupStyle.collectAsStateWithLifecycle()
    // Sona's own pop-up on, but not allowed by Android, does nothing: shown off, and asked for as it is turned on.
    val context = LocalContext.current
    var canPopUp by remember { mutableStateOf(AppPermission.DISPLAY_OVER_APPS.isGranted(context)) }
    LifecycleResumeEffect(Unit) {
        canPopUp = AppPermission.DISPLAY_OVER_APPS.isGranted(context)
        onPauseOrDispose {}
    }
    val isAllowed = canPopUp || popupStyle == VideoPopupStyle.ANDROID
    val requestPopUps = rememberPermissionRequest(AppPermission.DISPLAY_OVER_APPS) { canPopUp = it }

    SettingsSwitchItem(
        title = stringResource(R.string.video_resume_title),
        summary = stringResource(R.string.video_resume_summary),
        checked = resume,
        onCheckedChange = viewModel::setResume,
        icon = SonaIcons.Restore,
    )
    SettingsChoiceItem(
        title = stringResource(R.string.video_continue_watching_title),
        // In ContinueWatchingChoice's order, so an option's index is its choice.
        options = listOf(
            stringResource(R.string.video_continue_watching_ask),
            stringResource(R.string.video_continue_watching_continue),
            stringResource(R.string.video_continue_watching_from_start),
        ),
        selectedIndex = continueWatching.ordinal,
        onSelect = { viewModel.setContinueWatching(ContinueWatchingChoice.entries[it]) },
        icon = SonaIcons.Playlist,
    )
    SettingsSwitchItem(
        title = stringResource(R.string.video_rotate_to_fit_title),
        summary = stringResource(R.string.video_rotate_to_fit_summary),
        checked = rotateToFit,
        onCheckedChange = viewModel::setRotateToFit,
        icon = SonaIcons.AutoRotate,
    )
    SettingsSwitchItem(
        title = stringResource(R.string.video_auto_popup_title),
        summary = stringResource(R.string.video_auto_popup_summary),
        checked = autoPopup && isAllowed,
        onCheckedChange = { isOn ->
            viewModel.setAutoPopup(isOn)
            if (isOn && popupStyle == VideoPopupStyle.SONA) requestPopUps()
        },
        icon = SonaIcons.PictureInPicture,
    )
    SettingsChoiceItem(
        title = stringResource(R.string.video_popup_style_title),
        // In VideoPopupStyle's order, so an option's index is its style.
        options = listOf(stringResource(R.string.video_popup_style_android), stringResource(R.string.video_popup_style_sona)),
        selectedIndex = popupStyle.ordinal,
        onSelect = {
            val style = VideoPopupStyle.entries[it]
            viewModel.setPopupStyle(style)
            if (style == VideoPopupStyle.SONA) requestPopUps()
        },
        icon = SonaIcons.Palette,
    )
}

/** How the video player answers the hand: in Playback's gestures, with the music player's. */
@Composable
internal fun VideoGestureRows() {
    val viewModel: VideoSettingsViewModel = hiltViewModel()
    val gestures by viewModel.gestures.collectAsStateWithLifecycle()
    val doubleTapSeek by viewModel.doubleTapSeek.collectAsStateWithLifecycle()
    val longPressSpeedUp by viewModel.longPressSpeedUp.collectAsStateWithLifecycle()
    val longPressSpeed by viewModel.longPressSpeed.collectAsStateWithLifecycle()
    val longPressVibration by viewModel.longPressVibration.collectAsStateWithLifecycle()
    val zoomPan by viewModel.zoomPan.collectAsStateWithLifecycle()
    val speedFormat = stringResource(R.string.video_speed_format)

    SettingsSwitchItem(
        title = stringResource(R.string.video_gestures_title),
        summary = stringResource(R.string.video_gestures_summary),
        checked = gestures,
        onCheckedChange = viewModel::setGestures,
        icon = SonaIcons.TouchApp,
    )
    SettingsSwitchItem(
        title = stringResource(R.string.video_double_tap_seek_title),
        summary = stringResource(R.string.video_double_tap_seek_summary),
        checked = doubleTapSeek,
        onCheckedChange = viewModel::setDoubleTapSeek,
        icon = SonaIcons.FastForward,
    )
    SettingsSwitchItem(
        title = stringResource(R.string.video_long_press_speed_up_title),
        summary = stringResource(R.string.video_long_press_speed_up_summary),
        checked = longPressSpeedUp,
        onCheckedChange = viewModel::setLongPressSpeedUp,
        icon = SonaIcons.Speed,
    )
    FoldingColumn(visible = longPressSpeedUp) {
        // On the player's own scale - see PlaybackSpeed - from normal speed up.
        SettingsSliderItem(
            title = stringResource(R.string.video_long_press_speed_title),
            value = PlaybackSpeed.positionOf(longPressSpeed),
            onValueChangeFinished = { viewModel.setLongPressSpeed(PlaybackSpeed.at(it)) },
            valueRange = PlaybackSpeed.positionOf(PlaybackSpeed.NORMAL)..1f,
            formatValue = { speedFormat.format(PlaybackSpeed.format(PlaybackSpeed.at(it))) },
            defaultValue = PlaybackSpeed.positionOf(VideoSettings.LONG_PRESS_SPEED_DEFAULT),
            icon = SonaIcons.Speed,
        )
        SettingsSwitchItem(
            title = stringResource(R.string.video_long_press_vibration_title),
            checked = longPressVibration,
            onCheckedChange = viewModel::setLongPressVibration,
            icon = SonaIcons.Vibration,
        )
    }
    SettingsSwitchItem(
        title = stringResource(R.string.video_zoom_pan_title),
        summary = stringResource(R.string.video_zoom_pan_summary),
        checked = zoomPan,
        onCheckedChange = viewModel::setZoomPan,
        icon = SonaIcons.ZoomIn,
    )
}

@Composable
private fun SubtitleTextSize.label(): String =
    stringResource(
        when (this) {
            SubtitleTextSize.SMALL -> R.string.video_subtitle_text_size_small
            SubtitleTextSize.MEDIUM -> R.string.video_subtitle_text_size_medium
            SubtitleTextSize.LARGE -> R.string.video_subtitle_text_size_large
        },
    )

@Composable
private fun SubtitleFont.label(): String =
    stringResource(
        when (this) {
            SubtitleFont.SYSTEM -> R.string.font_system
            SubtitleFont.APP -> R.string.video_subtitle_font_app
            SubtitleFont.CUSTOM -> R.string.font_custom
        },
    )

@Composable
private fun SubtitleBackdrop.label(): String =
    stringResource(
        when (this) {
            SubtitleBackdrop.OUTLINE -> R.string.video_subtitle_backdrop_outline
            SubtitleBackdrop.SHADOW -> R.string.video_subtitle_backdrop_shadow
            SubtitleBackdrop.BOX -> R.string.video_subtitle_backdrop_box
        },
    )

@Composable
private fun SubtitlePosition.label(): String =
    stringResource(
        when (this) {
            SubtitlePosition.LOW -> R.string.video_subtitle_position_low
            SubtitlePosition.MIDDLE -> R.string.video_subtitle_position_middle
            SubtitlePosition.HIGH -> R.string.video_subtitle_position_high
        },
    )
