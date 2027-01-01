package com.lhacenmed.sona.feature.settings.appearance

import com.lhacenmed.sona.core.designsystem.R as DesignR
import androidx.compose.material3.Text
import com.lhacenmed.sona.core.designsystem.component.actionButton
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialog
import com.lhacenmed.sona.feature.player.background.isGlassBackgroundSupported
import com.lhacenmed.sona.core.datastore.MiniPlayerBackgroundStyle
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsLeadingIcon
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.lhacenmed.sona.feature.settings.screen.LyricsScreen
import com.lhacenmed.sona.feature.settings.screen.VideoPlayerAppearanceRows
import com.lhacenmed.sona.feature.settings.screen.BehaviorSettingsViewModel
import com.lhacenmed.sona.core.model.FastScrollTouchArea
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.datastore.CustomFont
import com.lhacenmed.sona.core.datastore.MiniPlayerButton
import com.lhacenmed.sona.core.datastore.PlayerBackgroundStyle
import com.lhacenmed.sona.core.designsystem.component.toast
import com.lhacenmed.sona.core.designsystem.effect.isHighRefreshRate
import com.lhacenmed.sona.core.designsystem.effect.rememberSupportedHighestFps
import com.lhacenmed.sona.core.designsystem.theme.CustomFontLoader
import com.lhacenmed.sona.core.model.AppFont
import com.lhacenmed.sona.core.model.CoverColorStyle
import com.lhacenmed.sona.core.model.ThemeMode
import com.lhacenmed.sona.core.model.WidgetColorSource
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.Screen
import com.lhacenmed.sona.feature.settings.R
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsChoiceItem
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsLinkItem
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsList
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsNavigationItem
import com.lhacenmed.sona.core.designsystem.component.section.FoldingColumn
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsSection
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsSectionDivider
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsSwitchItem
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsSwitchSplitItem
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsChoiceDialog
import java.util.Locale
import kotlin.math.roundToInt

/** Whether this device has wallpaper colours to offer: Material You arrived with Android 12. */
private val hasWallpaperColors = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * The player backgrounds this device can draw: blurring needs Android 12, so the plain blur is only
 * offered from there - as ArchiveTune offers it.
 */
private val playerBackgroundOptions = PlayerBackgroundStyle.entries.filter {
    it != PlayerBackgroundStyle.BLUR || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
}

/** The mini player backgrounds this device can draw: glass needs Android 12 - as ArchiveTune offers it. */
private val miniPlayerBackgroundOptions = MiniPlayerBackgroundStyle.entries.filter {
    it != MiniPlayerBackgroundStyle.GLASS || isGlassBackgroundSupported
}

/** How the app looks: its language, its theme and colours, its typeface, each player - the music's and the video's - and how it moves. */
data object AppearanceScreen : Screen {
    override val titleRes: Int get() = R.string.appearance_title

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.current
        val context = LocalContext.current
        val viewModel: AppearanceSettingsViewModel = hiltViewModel()
        val behaviorViewModel: BehaviorSettingsViewModel = hiltViewModel()
        val hapticsEnabled by behaviorViewModel.hapticsEnabled.collectAsStateWithLifecycle()
        val fastScrollTouchArea by behaviorViewModel.fastScrollTouchArea.collectAsStateWithLifecycle()
        val areTipsOn by behaviorViewModel.areTipsOn.collectAsStateWithLifecycle()
        val theme by viewModel.theme.collectAsStateWithLifecycle()
        val widgetColors by viewModel.widgetColors.collectAsStateWithLifecycle()
        val player by viewModel.player.collectAsStateWithLifecycle()
        val roundMode by viewModel.roundMode.collectAsStateWithLifecycle()
        val disableAnimations by viewModel.disableAnimations.collectAsStateWithLifecycle()
        val forceHighRefreshRate by viewModel.forceHighRefreshRate.collectAsStateWithLifecycle()
        var showSeekBarStyleDialog by rememberSaveable { mutableStateOf(false) }
        var isConfirmingGlass by rememberSaveable { mutableStateOf(false) }
        var isChoosingCoverColorStyle by rememberSaveable { mutableStateOf(false) }
        var isConfirmingVivid by rememberSaveable { mutableStateOf(false) }

        val isDarkTheme = theme.mode.isDark()
        // What each colour switch stands for right now: dynamic colours are both at once, and hold both.
        val usesWallpaperColors = hasWallpaperColors && (theme.dynamicColors || theme.wallpaperColors)
        val usesCoverColors = theme.dynamicColors || theme.coverColors

        val customFontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            pickCustomFont(context, uri, previousUri = theme.customFont?.uri)?.let(viewModel::setCustomFont)
        }
        val pickFont = { customFontPicker.launch(CustomFontLoader.supportedMimeTypes) }

        val languages = remember(context) { appLanguages(context) }
        // Kept here as well as by Android: a pick that reads the same as before - English on an English phone - changes
        // nothing in the configuration, so nothing recreates the screen to show it picked.
        var pickedLanguage by remember { mutableStateOf(pickedAppLanguage()) }
        val systemLanguages = remember(context) { systemLanguages(context) }
        val followed = remember(systemLanguages, languages) { followedLanguage(systemLanguages, languages) }
        // The device's own language, where Sona is not in it yet - English, or a later choice of the user's, stands in.
        val untranslated = systemLanguages.firstOrNull()?.takeIf { system -> languages.none { it.language == system.language } }

        SettingsList {
            SettingsSection(stringResource(R.string.appearance_language_section)) {
                SettingsChoiceItem(
                    title = stringResource(R.string.language_title),
                    icon = SonaIcons.Language,
                    // Following the system names the device's language that gives, which need not be its first - and
                    // none where Sona is in none of them, as English then is no choice of the device's.
                    options = listOf(
                        followed?.let { stringResource(R.string.language_system, languages.nameOf(it)) }
                            ?: stringResource(R.string.language_system_untranslated),
                    ) + languages.map(languages::nameOf),
                    // The system's while none is picked, or the one picked is no longer among them.
                    // Picked in the device's region, so matched as it reads rather than by its exact tag.
                    selectedIndex = pickedLanguage?.let { languages.indexOf(languages.bestMatchOf(it)) + 1 } ?: 0,
                    onSelect = { index ->
                        pickedLanguage = languages.getOrNull(index - 1)
                        pickAppLanguage(pickedLanguage?.inRegionOf(systemLanguages, languages))
                    },
                )
                if (untranslated != null && pickedLanguage == null) {
                    SettingsLinkItem(
                        title = stringResource(R.string.language_help_translate, emptyList<Locale>().nameOf(untranslated)),
                        summary = null,
                        url = TRANSLATE_URL,
                        leadingContent = { SettingsLeadingIcon(rememberVectorPainter(SonaIcons.Translate)) },
                    )
                }
            }

            SettingsSectionDivider()

            SettingsSection(stringResource(R.string.appearance_theme_section)) {
                SettingsChoiceItem(
                    title = stringResource(R.string.theme_title),
                    icon = SonaIcons.DarkMode,
                    options = ThemeMode.entries.map { themeModeLabel(it) },
                    selectedIndex = theme.mode.ordinal,
                    onSelect = { viewModel.setThemeMode(ThemeMode.entries[it]) },
                )
                // ArchiveTune's: only a dark theme has surfaces to turn black.
                FoldingColumn(visible = isDarkTheme) {
                    SettingsSwitchItem(
                        title = stringResource(R.string.black_theme_title),
                        icon = SonaIcons.Contrast,
                        summary = stringResource(R.string.black_theme_summary),
                        checked = theme.pureBlack,
                        onCheckedChange = viewModel::setPureBlack,
                    )
                }
                SettingsSwitchItem(
                    title = stringResource(R.string.dynamic_colors_title),
                    icon = SonaIcons.AutoAwesome,
                    summary = stringResource(R.string.dynamic_colors_summary),
                    checked = theme.dynamicColors,
                    onCheckedChange = viewModel::setDynamicColors,
                )
                // Dynamic colours are every other colour choice at once, so those open only once it is off.
                FoldingColumn(visible = !theme.dynamicColors) {
                    SettingsSwitchItem(
                        title = stringResource(R.string.wallpaper_colors_title),
                        icon = SonaIcons.Wallpaper,
                        summary = stringResource(
                            if (hasWallpaperColors) R.string.wallpaper_colors_summary else R.string.wallpaper_colors_unavailable,
                        ),
                        checked = usesWallpaperColors,
                        onCheckedChange = viewModel::setWallpaperColors,
                        enabled = hasWallpaperColors,
                    )
                    SettingsSwitchSplitItem(
                        title = stringResource(R.string.cover_colors_title),
                        icon = SonaIcons.CoverColors,
                        summary = if (usesCoverColors) coverColorStyleSummary(theme.coverColorStyle) else stringResource(R.string.cover_colors_summary),
                        checked = usesCoverColors,
                        onCheckedChange = viewModel::setCoverColors,
                        onClick = { isChoosingCoverColorStyle = true },
                    )
                    FoldingColumn(visible = !usesWallpaperColors) {
                        SettingsNavigationItem(
                            title = stringResource(R.string.color_palette_title),
                            icon = SonaIcons.Palette,
                            summary = colorPaletteLabel(theme.colorPalette),
                            onClick = { navigator.go(ColorPaletteScreen) },
                        )
                    }
                }
                SettingsChoiceItem(
                    title = stringResource(R.string.widget_colors_title),
                    icon = SonaIcons.Widgets,
                    // In WidgetColorSource's order, so an option's index is its source.
                    options = listOf(
                        stringResource(R.string.widget_colors_app),
                        stringResource(R.string.widget_colors_cover),
                        stringResource(R.string.widget_colors_white),
                        stringResource(R.string.widget_colors_black),
                    ),
                    selectedIndex = widgetColors.ordinal,
                    defaultIndex = WidgetColorSource.APP.ordinal,
                    onSelect = { viewModel.setWidgetColors(WidgetColorSource.entries[it]) },
                )
                SettingsChoiceItem(
                    title = stringResource(R.string.font_title),
                    icon = SonaIcons.Title,
                    options = AppFont.entries.map { fontLabel(it) },
                    selectedIndex = theme.font.ordinal,
                    defaultIndex = AppFont.Default.ordinal,
                    onSelect = { index ->
                        val font = AppFont.entries[index]
                        // The custom font becomes the font once one is picked, so it is never custom without one.
                        if (font == AppFont.CUSTOM && theme.customFont == null) pickFont() else viewModel.setFont(font)
                    },
                )
                FoldingColumn(visible = theme.font == AppFont.CUSTOM) {
                    SettingsNavigationItem(
                        title = stringResource(R.string.custom_font_title),
                        icon = SonaIcons.FileOpen,
                        summary = theme.customFont?.name?.ifBlank { null } ?: stringResource(R.string.custom_font_summary),
                        onClick = pickFont,
                    )
                }
            }

            SettingsSectionDivider()

            SettingsSection(stringResource(R.string.appearance_player_section)) {
                SettingsChoiceItem(
                    title = stringResource(R.string.player_background_title),
                    icon = SonaIcons.Image,
                    options = playerBackgroundOptions.map { playerBackgroundLabel(it) },
                    selectedIndex = playerBackgroundOptions.indexOf(player.background).coerceAtLeast(0),
                    defaultIndex = playerBackgroundOptions.indexOf(PlayerBackgroundStyle.Default),
                    onSelect = { viewModel.setPlayerBackground(playerBackgroundOptions[it]) },
                )
                FoldingColumn(visible = player.background == PlayerBackgroundStyle.CUSTOM) {
                    SettingsNavigationItem(
                        title = stringResource(R.string.customized_background_title),
                        icon = SonaIcons.AddPhotoAlternate,
                        summary = stringResource(R.string.customized_background_summary),
                        onClick = { navigator.go(CustomBackgroundScreen) },
                    )
                }
                SettingsChoiceItem(
                    title = stringResource(R.string.mini_player_background_title),
                    icon = SonaIcons.Image,
                    options = miniPlayerBackgroundOptions.map { miniPlayerBackgroundLabel(it) },
                    // Glass where it cannot be drawn is drawn blurred, and shown so.
                    selectedIndex = miniPlayerBackgroundOptions.indexOf(
                        player.miniPlayerBackground.takeIf { it in miniPlayerBackgroundOptions } ?: MiniPlayerBackgroundStyle.BLUR,
                    ),
                    defaultIndex = miniPlayerBackgroundOptions.indexOf(MiniPlayerBackgroundStyle.Default),
                    onSelect = { index ->
                        val style = miniPlayerBackgroundOptions[index]
                        // Glass is costly to draw: taken only once its cost is accepted.
                        if (style == MiniPlayerBackgroundStyle.GLASS) isConfirmingGlass = true else viewModel.setMiniPlayerBackground(style)
                    },
                )
                SettingsChoiceItem(
                    title = stringResource(R.string.mini_player_button_title),
                    icon = SonaIcons.SkipNext,
                    options = MiniPlayerButton.entries.map { miniPlayerButtonLabel(it) },
                    selectedIndex = player.miniPlayerButton.ordinal,
                    defaultIndex = MiniPlayerButton.Default.ordinal,
                    onSelect = { viewModel.setMiniPlayerButton(MiniPlayerButton.entries[it]) },
                )
                SettingsNavigationItem(
                    title = stringResource(R.string.player_slider_style_title),
                    icon = SonaIcons.LinearScale,
                    summary = seekBarStyleLabel(player.sliderStyle),
                    onClick = { showSeekBarStyleDialog = true },
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.lyrics_preview_title),
                    icon = SonaIcons.Lyrics,
                    summary = stringResource(R.string.lyrics_preview_summary),
                    checked = player.showsLyricsPreview,
                    onCheckedChange = viewModel::setShowsLyricsPreview,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.hide_player_thumbnail_title),
                    icon = SonaIcons.VisibilityOff,
                    summary = stringResource(R.string.hide_player_thumbnail_summary),
                    checked = player.hideThumbnail,
                    onCheckedChange = viewModel::setHideThumbnail,
                )
                SettingsNavigationItem(
                    title = stringResource(R.string.lyrics_title),
                    summary = stringResource(R.string.lyrics_summary),
                    onClick = { navigator.go(LyricsScreen) },
                    icon = SonaIcons.Lyrics,
                )
            }

            SettingsSectionDivider()

            SettingsSection(stringResource(R.string.appearance_video_player_section)) {
                VideoPlayerAppearanceRows()
            }

            SettingsSectionDivider()

            SettingsSection(stringResource(R.string.appearance_motion_section)) {
                SettingsSwitchItem(
                    title = stringResource(R.string.round_mode_title),
                    icon = SonaIcons.RoundedCorner,
                    summary = stringResource(R.string.round_mode_summary),
                    checked = roundMode,
                    onCheckedChange = viewModel::setRoundMode,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.disable_animations_title),
                    icon = SonaIcons.Animation,
                    summary = stringResource(R.string.disable_animations_summary),
                    checked = disableAnimations,
                    onCheckedChange = viewModel::setDisableAnimations,
                )
                // ArchiveTune's row: the fastest rate this display offers, and nothing to force on a
                // display with none above the standard one.
                val supportedHighestFps = rememberSupportedHighestFps()
                SettingsSwitchItem(
                    title = stringResource(R.string.high_refresh_rate_title),
                    icon = SonaIcons.Speed,
                    summary = stringResource(R.string.high_refresh_rate_summary, supportedHighestFps.roundToInt()),
                    checked = forceHighRefreshRate,
                    onCheckedChange = viewModel::setForceHighRefreshRate,
                    enabled = isHighRefreshRate(supportedHighestFps),
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.haptics_title),
                    icon = SonaIcons.Vibration,
                    summary = stringResource(R.string.haptics_summary),
                    checked = hapticsEnabled,
                    onCheckedChange = behaviorViewModel::setHapticsEnabled,
                )
                SettingsChoiceItem(
                    title = stringResource(R.string.fast_scroll_touch_area_title),
                    icon = SonaIcons.TouchApp,
                    options = FastScrollTouchArea.entries.map { fastScrollTouchAreaLabel(it) },
                    selectedIndex = fastScrollTouchArea.ordinal,
                    onSelect = { behaviorViewModel.setFastScrollTouchArea(FastScrollTouchArea.entries[it]) },
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.tips_title),
                    icon = SonaIcons.Lightbulb,
                    summary = stringResource(R.string.tips_summary),
                    checked = areTipsOn,
                    onCheckedChange = behaviorViewModel::setTipsOn,
                )
            }
        }

        if (showSeekBarStyleDialog) {
            SeekBarStyleDialog(
                selectedStyle = player.sliderStyle,
                onSelect = viewModel::setSliderStyle,
                onDismiss = { showSeekBarStyleDialog = false },
            )
        }
        if (isChoosingCoverColorStyle) {
            SettingsChoiceDialog(
                title = stringResource(R.string.cover_colors_title),
                icon = SonaIcons.CoverColors,
                options = CoverColorStyle.entries.map { coverColorStyleLabel(it) },
                tags = CoverColorStyle.entries.map { if (it == CoverColorStyle.VIVID) stringResource(R.string.cover_colors_experimental) else null },
                selectedIndex = theme.coverColorStyle.ordinal,
                // Both named, as the names say what each does.
                defaultIndex = null,
                onSelect = {
                    val style = CoverColorStyle.entries[it]
                    // Vivid ignores the theme, so it is taken only once that is accepted.
                    if (style == CoverColorStyle.VIVID && theme.coverColorStyle != style) isConfirmingVivid = true else viewModel.setCoverColorStyle(style)
                    isChoosingCoverColorStyle = false
                },
                onDismiss = { isChoosingCoverColorStyle = false },
            )
        }
        if (isConfirmingVivid) {
            VividDialog(
                onApply = {
                    viewModel.setCoverColorStyle(CoverColorStyle.VIVID)
                    isConfirmingVivid = false
                },
                onDismiss = { isConfirmingVivid = false },
            )
        }
        if (isConfirmingGlass) {
            GlassDialog(
                onApply = {
                    viewModel.setMiniPlayerBackground(MiniPlayerBackgroundStyle.GLASS)
                    isConfirmingGlass = false
                },
                onDismiss = { isConfirmingGlass = false },
            )
        }
    }
}

/** Whether the app is drawn dark under this mode - as `SonaTheme` decides it. */
@Composable
internal fun ThemeMode.isDark(): Boolean =
    when (this) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

/**
 * The font at [uri], kept readable across restarts, and the grant on [previousUri] let go - or null, with
 * the user told why, when it is not a `.ttf`. ArchiveTune's custom font picker.
 */
internal fun pickCustomFont(context: Context, uri: Uri, previousUri: String?): CustomFont? {
    if (!CustomFontLoader.isSupportedTtf(context, uri)) {
        context.toast(R.string.custom_font_invalid)
        return null
    }
    runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    if (previousUri != null && previousUri != uri.toString()) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(Uri.parse(previousUri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
    return CustomFont(uri = uri.toString(), name = CustomFontLoader.displayName(context, uri))
}

@Composable
private fun themeModeLabel(mode: ThemeMode): String =
    stringResource(
        when (mode) {
            ThemeMode.SYSTEM -> R.string.theme_system
            ThemeMode.LIGHT -> R.string.theme_light
            ThemeMode.DARK -> R.string.theme_dark
        },
    )

@Composable
private fun fontLabel(font: AppFont): String =
    stringResource(
        when (font) {
            AppFont.BRICOLAGE_GROTESQUE -> R.string.font_bricolage_grotesque
            AppFont.POPPINS_REGULAR -> R.string.font_poppins
            AppFont.SYSTEM -> R.string.font_system
            AppFont.INTER -> R.string.font_inter
            AppFont.CUSTOM -> R.string.font_custom
        },
    )

@Composable
private fun playerBackgroundLabel(style: PlayerBackgroundStyle): String =
    stringResource(
        when (style) {
            PlayerBackgroundStyle.FOLLOW_THEME -> R.string.background_follow_theme
            PlayerBackgroundStyle.GRADIENT -> R.string.background_gradient
            PlayerBackgroundStyle.BLUR -> R.string.background_blur
            PlayerBackgroundStyle.COLORING -> R.string.background_coloring
            PlayerBackgroundStyle.BLUR_GRADIENT -> R.string.background_blur_gradient
            PlayerBackgroundStyle.GLOW -> R.string.background_glow
            PlayerBackgroundStyle.GLOW_ANIMATED -> R.string.background_glow_animated
            PlayerBackgroundStyle.CUSTOM -> R.string.background_custom
        },
    )

@Composable
private fun miniPlayerBackgroundLabel(style: MiniPlayerBackgroundStyle): String =
    stringResource(
        when (style) {
            MiniPlayerBackgroundStyle.FOLLOW_THEME -> R.string.background_follow_theme
            MiniPlayerBackgroundStyle.GRADIENT -> R.string.background_gradient
            MiniPlayerBackgroundStyle.GLOW -> R.string.background_glow
            MiniPlayerBackgroundStyle.ACRYLIC -> R.string.background_acrylic
            MiniPlayerBackgroundStyle.BLUR -> R.string.background_blur
            MiniPlayerBackgroundStyle.GLASS -> R.string.background_glass
        },
    )

/** Glass's cost, said before it is taken - ArchiveTune's glass performance warning: Cancel, then Apply. */
@Composable
private fun GlassDialog(onApply: () -> Unit, onDismiss: () -> Unit) {
    val cancelLabel = stringResource(DesignR.string.confirmation_dialog_cancel)
    val applyLabel = stringResource(DesignR.string.action_apply)
    SonaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.glass_dialog_title),
        icon = SonaIcons.BlurOn,
        buttons = {
            actionButton(label = cancelLabel, onClick = onDismiss)
            actionButton(label = applyLabel, onClick = onApply)
        },
    ) {
        Text(text = stringResource(R.string.glass_dialog_message))
    }
}

@Composable
private fun VividDialog(onApply: () -> Unit, onDismiss: () -> Unit) {
    val cancelLabel = stringResource(DesignR.string.confirmation_dialog_cancel)
    val applyLabel = stringResource(DesignR.string.action_apply)
    SonaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.cover_colors_vivid_dialog_title),
        icon = SonaIcons.CoverColors,
        buttons = {
            actionButton(label = cancelLabel, onClick = onDismiss)
            actionButton(label = applyLabel, onClick = onApply)
        },
    ) {
        Text(text = stringResource(R.string.cover_colors_vivid_dialog_message))
    }
}

@Composable
private fun miniPlayerButtonLabel(button: MiniPlayerButton): String =
    stringResource(
        when (button) {
            MiniPlayerButton.SKIP_NEXT -> R.string.mini_player_button_skip_next
            MiniPlayerButton.REPEAT -> R.string.mini_player_button_repeat
            MiniPlayerButton.SHUFFLE -> R.string.mini_player_button_shuffle
            MiniPlayerButton.FAVORITE -> R.string.mini_player_button_favorite
        },
    )

@Composable
private fun fastScrollTouchAreaLabel(touchArea: FastScrollTouchArea): String =
    when (touchArea) {
        FastScrollTouchArea.NARROW -> stringResource(R.string.fast_scroll_touch_area_narrow)
        FastScrollTouchArea.STANDARD -> stringResource(R.string.fast_scroll_touch_area_standard)
        FastScrollTouchArea.WIDE -> stringResource(R.string.fast_scroll_touch_area_wide)
    }

@Composable
private fun coverColorStyleLabel(style: CoverColorStyle): String = stringResource(
    when (style) {
        CoverColorStyle.TINTED -> R.string.cover_colors_tinted
        CoverColorStyle.VIVID -> R.string.cover_colors_vivid
    },
)

@Composable
private fun coverColorStyleSummary(style: CoverColorStyle): String = stringResource(
    when (style) {
        CoverColorStyle.TINTED -> R.string.cover_colors_tinted_summary
        CoverColorStyle.VIVID -> R.string.cover_colors_vivid_summary
    },
)
