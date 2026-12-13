package com.lhacenmed.sona.feature.settings.appearance

import com.lhacenmed.sona.core.designsystem.component.settings.SettingsSliderItem
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.lhacenmed.sona.core.datastore.CustomBackground
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.SonaTopAppBar
import com.lhacenmed.sona.core.designsystem.component.fastscroll.FastScroller
import com.lhacenmed.sona.core.designsystem.component.toast
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.designsystem.theme.buttonPressShapes
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.Screen
import com.lhacenmed.sona.feature.player.background.customBackgroundColorFilter
import com.lhacenmed.sona.feature.player.background.customBackgroundScrim
import com.lhacenmed.sona.feature.settings.R
import kotlin.math.roundToInt
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons

/** From this width the previews stand beside the adjustments rather than above them. */
private val ExpandedContentBreakpoint = 840.dp
private const val PLAYER_PREVIEW_ASPECT_RATIO = 718f / 1518f
private const val LYRICS_PREVIEW_ASPECT_RATIO = 720f / 1386f

/**
 * The image the custom player background draws, and how it is adjusted - ArchiveTune's
 * `CustomizeBackground`: previewed under the player and the lyrics as it is adjusted.
 *
 * The image is copied in as it is picked. An adjustment is shown as it is dragged and kept once let go, so a
 * drag writes the setting once rather than on every frame of it.
 */
data object CustomBackgroundScreen : Screen {

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val navigator = LocalNavigator.current
        val viewModel: AppearanceSettingsViewModel = hiltViewModel()
        val player by viewModel.player.collectAsStateWithLifecycle()
        val stored = player.customBackground

        var blur by remember(stored.blur) { mutableFloatStateOf(stored.blur) }
        var contrast by remember(stored.contrast) { mutableFloatStateOf(stored.contrast) }
        var brightness by remember(stored.brightness) { mutableFloatStateOf(stored.brightness) }

        val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            viewModel.setCustomBackgroundImage(uri.toString()) { succeeded ->
                if (!succeeded) context.toast(R.string.custom_background_read_error)
            }
        }

        val adjustments = @Composable {
            AdjustmentSection(
                blur = blur,
                contrast = contrast,
                brightness = brightness,
                onBlurChange = { blur = it },
                onContrastChange = { contrast = it },
                onBrightnessChange = { brightness = it },
                onBlurChangeFinished = viewModel::setCustomBackgroundBlur,
                onContrastChangeFinished = viewModel::setCustomBackgroundContrast,
                onBrightnessChangeFinished = viewModel::setCustomBackgroundBrightness,
                onReset = {
                    viewModel.setCustomBackgroundBlur(CustomBackground.DEFAULT_BLUR)
                    viewModel.setCustomBackgroundContrast(CustomBackground.DEFAULT_TONE)
                    viewModel.setCustomBackgroundBrightness(CustomBackground.DEFAULT_TONE)
                },
            )
            FilledTonalButton(onClick = navigator::back, shapes = buttonPressShapes(), modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(DesignR.string.settings_dialog_save))
            }
        }
        val image = @Composable {
            PreviewSection(
                background = CustomBackground(stored.imageUri, blur, contrast, brightness),
            )
            ImageActions(
                hasImage = stored.imageUri != null,
                onChooseImage = { pickImage.launch(arrayOf("image/*")) },
                onRemoveImage = { viewModel.setCustomBackgroundImage(null) {} },
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            SonaTopAppBar(
                title = stringResource(R.string.customized_background_title),
                subtitle = stringResource(R.string.custom_background_subtitle),
                onNavigateBack = navigator::back,
            )
            val scrollState = rememberScrollState()
            FastScroller(scrollState, Modifier.fillMaxSize()) { overscrollEffect ->
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState, overscrollEffect = overscrollEffect)
                        .padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = LocalBottomContentPadding.current),
                ) {
                    if (maxWidth >= ExpandedContentBreakpoint) {
                        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.Top) {
                            Column(modifier = Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(16.dp)) { image() }
                            Column(modifier = Modifier.weight(0.9f), verticalArrangement = Arrangement.spacedBy(16.dp)) { adjustments() }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            image()
                            adjustments()
                        }
                    }
                }
            }
        }
    }
}

/** The image under the player and under the lyrics, as the background draws it. */
@Composable
private fun PreviewSection(background: CustomBackground) {
    val imageUri = remember(background.imageUri) { background.imageUri?.let(Uri::parse) }
    val colorFilter = remember(background.contrast, background.brightness) {
        customBackgroundColorFilter(background.contrast, background.brightness)
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text = stringResource(R.string.preview), style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                PreviewPane(
                    title = stringResource(R.string.custom_background_preview_player),
                    overlayRes = R.drawable.custom_background_preview_player,
                    aspectRatio = PLAYER_PREVIEW_ASPECT_RATIO,
                    imageUri = imageUri,
                    blur = background.blur,
                    colorFilter = colorFilter,
                    modifier = Modifier.weight(1f),
                )
                PreviewPane(
                    title = stringResource(R.string.custom_background_preview_lyrics),
                    overlayRes = R.drawable.custom_background_preview_lyrics,
                    aspectRatio = LYRICS_PREVIEW_ASPECT_RATIO,
                    imageUri = imageUri,
                    blur = background.blur,
                    colorFilter = colorFilter,
                    modifier = Modifier.weight(1f),
                )
            }
            if (imageUri == null) {
                Text(
                    text = stringResource(R.string.custom_background_preview_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PreviewPane(
    title: String,
    overlayRes: Int,
    aspectRatio: Float,
    imageUri: Uri?,
    blur: Float,
    colorFilter: ColorFilter,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            if (imageUri == null) {
                Icon(
                    imageVector = SonaIcons.Image,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(32.dp),
                )
            } else {
                AsyncImage(
                    model = imageUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = colorFilter,
                    modifier = Modifier.matchParentSize().blur(blur.dp),
                )
                Box(modifier = Modifier.matchParentSize().background(customBackgroundScrim))
                Image(
                    painter = painterResource(overlayRes),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.matchParentSize(),
                )
            }
        }
    }
}

@Composable
private fun ImageActions(
    hasImage: Boolean,
    onChooseImage: () -> Unit,
    onRemoveImage: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(
            onClick = onChooseImage,
            shapes = buttonPressShapes(),
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(if (hasImage) SonaIcons.Edit else SonaIcons.Image, contentDescription = null)
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(if (hasImage) R.string.custom_background_replace_image else R.string.custom_background_add_image))
        }
        // Kept while there is nothing to remove, disabled, so the buttons do not shift as an image comes and goes.
        OutlinedButton(
            onClick = onRemoveImage,
            enabled = hasImage,
            shapes = buttonPressShapes(),
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(SonaIcons.Delete, contentDescription = null)
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.custom_background_remove_image))
        }
    }
}

@Composable
private fun AdjustmentSection(
    blur: Float,
    contrast: Float,
    brightness: Float,
    onBlurChange: (Float) -> Unit,
    onContrastChange: (Float) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onBlurChangeFinished: (Float) -> Unit,
    onContrastChangeFinished: (Float) -> Unit,
    onBrightnessChangeFinished: (Float) -> Unit,
    onReset: () -> Unit,
) {
    val blurUnit = stringResource(R.string.custom_background_blur_value)
    val scaleUnit = stringResource(R.string.custom_background_scale_value)
    val blurFormat = { value: Float -> blurUnit.format(value.roundToInt()) }
    val scaleFormat = { value: Float -> scaleUnit.format((value * 100f).roundToInt()) }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.custom_background_adjustments),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Text(
            text = stringResource(R.string.custom_background_adjustments_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            SettingsSliderItem(
                title = stringResource(R.string.custom_background_blur),
                value = blur,
                onValueChange = onBlurChange,
                onValueChangeFinished = onBlurChangeFinished,
                valueRange = CustomBackground.BLUR_RANGE,
                formatValue = blurFormat,
                defaultValue = CustomBackground.DEFAULT_BLUR,
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = SonaComponentStyle.ContentHorizontalPadding), color = MaterialTheme.colorScheme.outlineVariant)
            SettingsSliderItem(
                title = stringResource(R.string.custom_background_contrast),
                value = contrast,
                onValueChange = onContrastChange,
                onValueChangeFinished = onContrastChangeFinished,
                valueRange = CustomBackground.TONE_RANGE,
                formatValue = scaleFormat,
                defaultValue = CustomBackground.DEFAULT_TONE,
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = SonaComponentStyle.ContentHorizontalPadding), color = MaterialTheme.colorScheme.outlineVariant)
            SettingsSliderItem(
                title = stringResource(R.string.custom_background_brightness),
                value = brightness,
                onValueChange = onBrightnessChange,
                onValueChangeFinished = onBrightnessChangeFinished,
                valueRange = CustomBackground.TONE_RANGE,
                formatValue = scaleFormat,
                defaultValue = CustomBackground.DEFAULT_TONE,
            )
        }
        OutlinedButton(
            onClick = onReset,
            enabled = blur != CustomBackground.DEFAULT_BLUR || contrast != CustomBackground.DEFAULT_TONE || brightness != CustomBackground.DEFAULT_TONE,
            shapes = buttonPressShapes(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(DesignR.string.dialog_reset))
        }
    }
}
