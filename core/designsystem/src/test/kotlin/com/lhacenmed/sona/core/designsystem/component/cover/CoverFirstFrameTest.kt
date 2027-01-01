package com.lhacenmed.sona.core.designsystem.component.cover

import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.toAndroidUri
import com.lhacenmed.sona.core.designsystem.component.SonaCoverArt
import com.lhacenmed.sona.core.designsystem.theme.CoverStyle
import com.lhacenmed.sona.core.designsystem.theme.LocalCoverStyle
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class CoverFirstFrameTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @OptIn(DelicateCoilApi::class)
    @Test
    fun `a cover in memory is drawn on the first frame, and one on its way has the glyph until then`() {
        val arrival = CompletableDeferred<Unit>()
        val red = createBitmap(200, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(rule.activity).components {
                add(Fetcher.Factory<coil3.Uri> { data, _, _ ->
                    Fetcher {
                        if (data.toAndroidUri().lastPathSegment == "late") arrival.await()
                        ImageFetchResult(red.asImage(), isSampled = false, DataSource.DISK)
                    }
                })
            }.build(),
        )
        var isSecondShown by mutableStateOf(false)
        rule.setContent {
            CompositionLocalProvider(LocalCoverStyle provides CoverStyle(true, null, true, true)) {
                Row {
                    SonaCoverArt("content://covers/late", null, Modifier.testTag("first"))
                    if (isSecondShown) SonaCoverArt("content://covers/late", null, Modifier.testTag("second"))
                }
            }
        }
        fun centre(tag: String): Int {
            val at = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            return rule.onRoot().captureToImage().asAndroidBitmap()[at.center.x.toInt(), (at.center.y + at.height / 6).toInt()]
        }
        assertNotEquals(Color.RED, centre("first"))
        arrival.complete(Unit)
        rule.waitUntil(5_000) { centre("first") == Color.RED }

        // One frame, and no more.
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread {
            isSecondShown = true
            Snapshot.sendApplyNotifications()
        }
        rule.mainClock.advanceTimeByFrame()
        assertEquals(Color.RED, centre("second"))
    }
}
