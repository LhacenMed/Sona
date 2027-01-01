package com.lhacenmed.sona.feature.library.cleanup

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.data.duplicates.CopySearch
import com.lhacenmed.sona.core.data.duplicates.CopySearchStep
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.SonaPathBar
import com.lhacenmed.sona.core.designsystem.component.SonaTopAppBar
import com.lhacenmed.sona.core.designsystem.theme.CoverStyle
import com.lhacenmed.sona.core.designsystem.theme.SonaTheme
import com.lhacenmed.sona.core.designsystem.theme.ThemeColors
import com.lhacenmed.sona.core.designsystem.theme.ThemeConfig
import com.lhacenmed.sona.core.model.AppFont
import com.lhacenmed.sona.core.model.CopyGroup
import com.lhacenmed.sona.core.model.FastScrollTouchArea
import com.lhacenmed.sona.core.model.ThemeMode
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.library.move.Destination
import com.lhacenmed.sona.feature.library.move.DestinationRow
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE], qualifiers = "w400dp-h760dp-night-420dpi")
class CleanUpTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    /** Pictures only where SHOTS names a folder of them. */
    private val covers = listOf("jjk", "gotham", "swalla").map { "file://${System.getenv("SHOTS")}/$it.png" }

    /** Robolectric aborts where the first file opened is opened off the main thread, as the image loader does. */
    @Before
    fun openAPictureHere() {
        val picture = File(covers.first().removePrefix("file://"))
        if (picture.exists()) picture.inputStream().use { BitmapFactory.decodeFileDescriptor(it.fd) }
    }

    private fun track(id: Long, title: String, path: String, kilobits: Int, cover: Int) = Track(
        id = id, mediaStoreId = id, title = title, artist = "Artist", artistId = 1, album = "", albumId = 1, genre = null, genreId = null, path = path,
        folderPath = path.substringBeforeLast('/'), durationMs = 211_000, trackNumber = null, discNumber = null, year = null, dateAddedSeconds = id,
        coverArtUri = covers[cover], isManuallyScanned = false, isVideo = false, sizeBytes = kilobits * 211_000L / 8,
    )

    private val likely = CopyGroup(
        listOf(track(1, "Trance", "/sd/Music/Metro Boomin - Trance.mp3", 320, 0), track(2, "AUD-20260425-WA0006", "/sd/WhatsApp Audio/AUD-20260425-WA0006.mp3", 64, 0)),
        matchPercent = 98,
    )
    private val unsure = CopyGroup(
        listOf(track(3, "Swalla", "/sd/Music/Swalla.m4a", 256, 2), track(4, "Swalla", "/sd/Download/Jason Derulo - Swalla (Official Video).mp3", 128, 2), track(5, "Swalla", "/sd/Download/swalla.mp3", 96, 2)),
        matchPercent = 87,
    )

    private fun show(content: @Composable () -> Unit) = rule.setContent {
        SonaTheme(ThemeConfig(ThemeMode.DARK, false, ThemeColors.Seed(Color(0xFFB5552B)), AppFont.Default, null), CoverStyle(true, null, true, true), FastScrollTouchArea.Default) {
            Surface(Modifier.fillMaxSize()) { CompositionLocalProvider(LocalBottomContentPadding provides 0.dp, content = content) }
        }
    }

    private fun shot(name: String) {
        val folder = System.getenv("SHOTS") ?: return
        repeat(15) { Thread.sleep(100); rule.waitForIdle() }
        File(folder, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `the overview opens only what there is something in`() {
        var search by mutableStateOf(CopySearch(listOf(likely), CopySearchStep.LISTENING, done = 312, total = 1044, current = unsure.tracks[1], secondsLeft = 400))
        val opened = mutableListOf<Boolean>()
        val asked = mutableListOf<String>()
        show {
            Column {
                SonaTopAppBar(title = "Clean up", onNavigateBack = {})
                CleanUpOverview(search, doubtful = listOf(track(9, "AUD", "/a/AUD.mp3", 32, 1)), onLook = { asked += "look" }, onStop = { asked += "stop" }, onOpenCopies = opened::add, onOpenDoubtful = {})
            }
        }
        rule.onNodeWithText("29%").assertExists()
        rule.onNodeWithText("312 of 1044 checked · About 7 min left").assertExists()
        rule.onNodeWithText("Exact copies").assertIsNotEnabled()
        shot("cleanup-searching")
        rule.onNodeWithText("Stop").performClick()
        search = search.copy(step = CopySearchStep.STOPPED, current = null, secondsLeft = null)
        rule.onNodeWithText("Stopped at 312 of 1044").assertExists()
        rule.onNodeWithText("Continue").performClick()
        rule.runOnIdle { assertEquals(listOf("stop", "look"), asked) }
        // All files but the last listened to is not all of it.
        assertEquals(99, search.copy(done = 1043).percent)
        search = CopySearch(listOf(CopyGroup(likely.tracks, matchPercent = 100), likely, unsure), CopySearchStep.DONE, unreadCount = 1)
        rule.onNodeWithText("Exact copies").performClick()
        rule.onNodeWithText("Likely the same").performClick()
        rule.runOnIdle { assertEquals(listOf(true, false), opened) }
        shot("cleanup-overview")
    }

    @Test
    fun `one of each group always stays, and only the sure ones go unasked`() {
        assertEquals(CopyChoice(1, setOf(2)), likely.firstChoice())
        assertEquals(CopyChoice(3, emptySet()), unsure.firstChoice())
        // Kept in place of the other, it takes its place among what goes.
        assertEquals(CopyChoice(2, setOf(1)), likely.firstChoice().keeping(2))
        assertEquals(CopyChoice(4, emptySet()), unsure.firstChoice().keeping(4))
        assertEquals(CopyChoice(1, emptySet()), likely.firstChoice().toggled(2))
        assertEquals(CopyChoice(1, setOf(2)), likely.firstChoice().toggled(1))

        var choice by mutableStateOf(unsure.firstChoice())
        show {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CopyGroupCard(likely, likely.firstChoice(), onOpen = {}, onToggle = {})
                CopyGroupCard(unsure, choice, onOpen = {}, onToggle = { choice = choice.toggled(it) })
            }
        }
        rule.onNodeWithText("swalla.mp3").performClick()
        rule.runOnIdle { assertEquals(setOf(5L), choice.goingIds) }
        shot("cleanup-copies")
    }

    @Test
    fun `a press on a compared copy keeps it`() {
        var kept by mutableStateOf(1L)
        show {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                likely.tracks.forEach { ComparedCopy(it, plays = it.id.toInt() * 3, isKept = it.id == kept, isPlaying = false, onKeep = { kept = it.id }, onPlay = {}) }
            }
        }
        shot("cleanup-compare")
        rule.onNodeWithText("Keep this one", useUnmergedTree = true).performClick()
        rule.runOnIdle { assertEquals(2L, kept) }
    }

    @Test
    fun `a folder to move to opens with a press`() {
        var opened: String? = null
        show {
            Column {
                SonaTopAppBar(title = "Move 12 songs", onNavigateBack = {})
                SonaPathBar(levels = listOf("Internal storage", "Music"), onOpen = {})
                listOf(Destination("/m/Arabic", "Arabic", 48), Destination("/m/Gym", "Gym", 1), Destination("/m/New", "New", 0)).forEach { folder ->
                    DestinationRow(folder, onOpen = { opened = folder.path })
                }
            }
        }
        shot("move-files")
        rule.onNodeWithText("Gym").performClick()
        rule.runOnIdle { assertEquals("/m/Gym", opened) }
    }
}
