package com.lhacenmed.sona.core.navigation.stack

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.component.liftedTopBarBackground
import com.lhacenmed.sona.core.designsystem.component.screen.pageArtwork
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageBackdropTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun preview(content: @Composable () -> Unit) {
        rule.setContent {
            Box(Modifier.size(200.dp).background(Color.Black).testTag("window")) {
                PageBox(Color.Black, corner = { 0f }, paint = { _, _ -> Paint(scale = 0.8f, scrim = SCRIM_ALPHA) }, content = content)
            }
        }
    }

    @Test
    fun `exposed top and sides follow the lift of a nested bar without copying its foreground`() {
        var lift by mutableFloatStateOf(0f)
        preview {
            MaterialTheme(colorScheme = lightColorScheme(surface = Color.Red, surfaceContainer = Color.Blue)) {
                PageBox(Color.Black, corner = { 0f }, paint = { _, _ -> Still }) {
                    Box(Modifier.fillMaxWidth().height(50.dp).liftedTopBarBackground { lift }) {
                        Box(Modifier.size(20.dp).background(Color.Green))
                    }
                }
            }
        }
        for (fraction in listOf(0f, 0.5f, 1f)) {
            rule.runOnIdle { lift = fraction }
            val image = rule.onNodeWithTag("window").captureToImage().toPixelMap()
            val bar = image[image.width / 2, image.height / 5]
            assertEquals(bar, image[image.width / 2, 2])
            assertEquals(bar, image[2, image.height / 5])
            val expected = lerp(Color.Red, Color.Blue, fraction)
            assertEquals(expected.red * (1f - SCRIM_ALPHA), bar.red, 0.01f)
            assertEquals(expected.green * (1f - SCRIM_ALPHA), bar.green, 0.01f)
            assertEquals(expected.blue * (1f - SCRIM_ALPHA), bar.blue, 0.01f)
        }
    }

    @Test
    fun `only background artwork reaches the window edges`() {
        var fraction by mutableFloatStateOf(0f)
        preview {
            Box(Modifier.fillMaxSize().pageArtwork().background(lerp(Color.Blue, Color.Green, fraction)))
            Box(Modifier.fillMaxSize().background(Color.Red))
        }
        for (progress in listOf(0f, 0.5f, 1f)) {
            rule.runOnIdle { fraction = progress }
            val image = rule.onNodeWithTag("window").captureToImage().toPixelMap()
            val expected = lerp(Color.Blue, Color.Green, progress)
            assertEquals(expected.blue * (1f - SCRIM_ALPHA), image[2, 2].blue, 0.01f)
            assertEquals(expected.green * (1f - SCRIM_ALPHA), image[2, 2].green, 0.01f)
            assertEquals(1f - SCRIM_ALPHA, image[image.width / 2, image.height / 2].red, 0.01f)
        }
    }
}
