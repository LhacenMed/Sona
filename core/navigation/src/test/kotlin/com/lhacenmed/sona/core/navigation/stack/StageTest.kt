package com.lhacenmed.sona.core.navigation.stack

import androidx.compose.ui.unit.Density
import androidx.navigation3.runtime.NavEntry
import androidx.navigationevent.NavigationEvent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class StageTest {
    private fun entry(id: Int) = NavEntry(OpenScreen(id, null), contentKey = id) {}

    private fun Stage.x(key: Int) = checkNotNull(paint(key))(Density(1f), 1600f, 900f).x

    @Test
    fun `the last pose survives the gap between Android going idle and committing back`() = runBlocking {
        val gesture = BackGesture(BackMotion.SLIDE)
        gesture.hold(NavigationEvent(swipeEdge = NavigationEvent.EDGE_LEFT, progress = 0f, touchY = 100f))
        gesture.hold(NavigationEvent(swipeEdge = NavigationEvent.EDGE_LEFT, progress = 0.6f, touchY = 140f))
        val preview = checkNotNull(gesture.pose)
        val committed = checkNotNull(gesture.letGo())
        assertEquals(40f, preview.dy)
        assertEquals(preview.q, committed.q)
        assertEquals(preview.dy, committed.dy)
    }

    @Test
    fun `a screen comes in from the end and leaves to it, whichever side that is`() {
        for ((isRtl, end) in listOf(false to 1f, true to -1f)) {
            val stage = Stage().apply { back.isRtl = isRtl }
            stage.sync(listOf(entry(0)), isArrival = false)
            stage.sync(listOf(entry(0), entry(1)), isArrival = false)
            assertEquals(end * 100, stage.x(1))

            stage.sync(listOf(entry(0)), isArrival = false)
            // Under the one leaving, it drifts back from the start.
            assertEquals(-end * 1600 / 30, stage.x(0), 0.01f)
        }
    }

    @Test
    fun `what a covered screen lays over the window never shows on the one covering it`() {
        val stage = Stage()
        stage.sync(listOf(entry(0)), isArrival = false)
        stage.sync(listOf(entry(0), entry(1)), isArrival = false)
        stage.done(checkNotNull(stage.move))
        assertEquals(0f, stage.overlayAlpha(0))
        assertEquals(1f, stage.overlayAlpha(1))

        // Going back, it comes in with its screen.
        stage.sync(listOf(entry(0)), isArrival = false)
        assertEquals(0f, stage.overlayAlpha(0))
        stage.done(checkNotNull(stage.move))
        assertEquals(1f, stage.overlayAlpha(0))
    }
}
