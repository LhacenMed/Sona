package com.lhacenmed.sona.core.designsystem.component.cover

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val SIZE = 300

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class GridCoverComposersTest {

    /** Covers of a colour each. */
    private fun covers(count: Int): List<Bitmap> =
        List(count) { index -> createBitmap(90, 90).apply { eraseColor(Color.HSVToColor(floatArrayOf(index * 360f / count, 1f, 1f))) } }

    @Test
    fun aGridIsThreeByThreeOrTwoByTwo() {
        val nine = covers(9)
        val three = composeGrid(nine, SIZE, 0.1f)
        repeat(9) { index ->
            assertEquals(nine[index][45, 45].toLong(), three[SIZE * (index % 3 * 2 + 1) / 6, SIZE * (index / 3 * 2 + 1) / 6].toLong())
        }
        val eight = covers(8)
        val two = composeGrid(eight, SIZE, 0.1f)
        assertEquals(eight[3][45, 45].toLong(), two[SIZE * 3 / 4, SIZE * 3 / 4].toLong())
    }

    @Test
    fun aSlantedWallRunsOffEveryEdge() {
        for (count in 4..9) {
            val wall = composeSlanted(covers(count), SIZE, 0f)
            // No stretch of an edge is left bare: only the gaps between the covers are clear.
            for (corner in listOf(0 to 0, SIZE - 30 to 0, 0 to SIZE - 30, SIZE - 30 to SIZE - 30)) {
                val drawn = (0 until 900).count { Color.alpha(wall[corner.first + it % 30, corner.second + it / 30]) == 255 }
                assertTrue("$count covers leave the corner at $corner bare: $drawn", drawn > 300)
            }
        }
    }
}
