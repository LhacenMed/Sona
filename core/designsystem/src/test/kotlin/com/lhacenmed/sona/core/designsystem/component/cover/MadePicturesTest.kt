package com.lhacenmed.sona.core.designsystem.component.cover

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Size
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import coil3.disk.DiskCache
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MadePicturesTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var cache: DiskCache
    private val made = AtomicInteger()

    @Before
    fun setUp() {
        cache = DiskCache.Builder().directory(folder.root.toOkioPath()).maxSizeBytes(50_000_000).build()
    }

    /** A wide picture of one colour, filling the side asked. */
    private suspend fun picture(side: Int, width: Int, height: Int = width, key: String = "video") =
        MadePictures.get(cache, key, Size(width, height), Bitmap.Config.ARGB_8888) { asked ->
            assertEquals(side, asked)
            made.incrementAndGet()
            delay(50.milliseconds)
            createBitmap(asked * 16 / 9, asked).apply { eraseColor(Color.RED); setHasAlpha(false) }
        }

    @Test
    fun `a picture is made once for every size it is drawn at`() = runBlocking {
        for ((width, height) in listOf(147 to 147, 126 to 126, 262 to 147, 360 to 360, 48 to 48)) {
            val drawn = checkNotNull(picture(side = 360, width, height))
            assertTrue("${drawn.width}x${drawn.height} for ${width}x$height", drawn.width > width - 2 && drawn.height > height - 2)
            // No larger than it takes to fill it.
            assertTrue(abs(drawn.width - width) < 3 || abs(drawn.height - height) < 3)
            assertTrue(Color.red(drawn[drawn.width / 2, drawn.height / 2]) > 240)
        }
        assertEquals(1, made.get())
        // Drawn far larger, it is made to fill that - and is what every smaller size is read from in its turn.
        picture(side = 720, 460)
        picture(side = 720, 700)
        assertEquals(2, made.get())
    }

    @Test
    fun `asked for in many places at once, it is made in one`() = runBlocking {
        List(12) { async(Dispatchers.Default) { picture(side = 360, width = 100 + it) } }.awaitAll()
        assertEquals(1, made.get())
        // Another picture is another's work.
        picture(side = 360, width = 100, key = "other")
        assertEquals(2, made.get())
    }

    @Test
    fun `a collage's gaps stay clear once kept`() = runBlocking {
        suspend fun collage() = MadePictures.get(cache, "collage", Size(200, 200), Bitmap.Config.ARGB_8888) { composeGrid(List(4) { createBitmap(90, 90).apply { eraseColor(Color.BLUE) } }, it, 0.1f) }
        collage()
        val kept = checkNotNull(collage())
        assertTrue(Color.alpha(kept[100, 100]) < 40)
        assertTrue(Color.alpha(kept[50, 50]) > 240)
    }

    @Test
    fun `one that cannot be made is asked for again another time`() = runBlocking {
        assertNull(MadePictures.get(cache, "none", Size(100, 100), Bitmap.Config.ARGB_8888) { null })
        assertEquals(1, cache.let { picture(side = 360, width = 100, key = "none"); made.get() })
    }
}
