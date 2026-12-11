package com.lhacenmed.sona.feature.player.lyrics

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.component.shimmer
import kotlin.random.Random

/** Placeholder lines while the lyrics are read - ArchiveTune's `ShimmerHost`, on Sona's shimmer. */
@Composable
internal fun ShimmerHost(content: @Composable () -> Unit) {
    Column(
        modifier =
            Modifier
                .shimmer()
                .graphicsLayer(alpha = 0.99f)
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(listOf(Color.Black, Color.Transparent)),
                        blendMode = BlendMode.DstIn,
                    )
                },
    ) {
        content()
    }
}

@Composable
internal fun TextPlaceholder() {
    Box(
        modifier =
            Modifier
                .padding(vertical = 4.dp)
                .height(16.dp)
                .fillMaxWidth(remember { 0.25f + Random.nextFloat() * 0.5f })
                .clip(RoundedCornerShape(0.dp))
                .background(MaterialTheme.colorScheme.onSurface),
    )
}
