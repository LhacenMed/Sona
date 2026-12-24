package com.lhacenmed.sona.feature.video.popup

import android.content.Context
import android.os.Build
import android.util.Rational
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
class AndroidPopupTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun shapeOf(width: Int, height: Int) = context.popupParams(AndroidPopup(videoWidth = width, videoHeight = height)).aspectRatio

    @Test
    fun `it is shaped as the picture, within what Android allows`() {
        assertEquals(Rational(4, 3), shapeOf(640, 480))
        assertEquals(Rational(239, 100), shapeOf(4000, 1000))
        assertEquals(Rational(100, 239), shapeOf(1000, 4000))
        assertEquals(Rational(16, 9), shapeOf(0, 0))
    }

    @Test
    fun `next is there always, and pressed only while a video comes after`() {
        fun actions(canSkipNext: Boolean) = context.popupParams(AndroidPopup(canSkipNext = canSkipNext)).actions
        assertEquals(3, actions(canSkipNext = false).size)
        assertTrue(actions(canSkipNext = true).last().isEnabled)
        assertFalse(actions(canSkipNext = false).last().isEnabled)
    }
}
