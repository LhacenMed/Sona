package com.lhacenmed.sona.feature.video

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Frames as fast as they are asked for. */
private class Frames : MonotonicFrameClock {
    private var nanos = 0L
    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
        nanos += 16_000_000L
        return onFrame(nanos)
    }
}

class VideoPlacementTest {
    private val room = Rect(40f, 100f, 1040f, 2000f)
    private val placement = VideoPlacement().apply {
        window = Size(1080f, 2280f)
        room = { this@VideoPlacementTest.room }
        picture = { fitted(16f / 9) }
    }

    @Test
    fun `full, it is drawn as it is laid out`() = runBlocking {
        placement.presence.snapTo(1f)
        val placed = placement.placed(Density(1f), floatingCorner = 16f)
        assertTrue(placement.isFull)
        assertEquals(1f, placed.scale, 0.001f)
        assertEquals(Offset.Zero, placed.offset)
        assertEquals(Rect(Offset.Zero, placement.window), placed.clip)
    }

    @Test
    fun `floating, the picture alone stands in its corner, in its own shape`() = runBlocking {
        placement.presence.snapTo(1f)
        placement.expansion.snapTo(0f)
        val at = placement.floating()
        assertEquals(16f / 9, at.width / at.height, 0.01f)
        assertTrue((room.bottomLeft - at.bottomLeft).getDistance() < 1f)
        val placed = placement.placed(Density(1f), floatingCorner = 16f)
        assertEquals(placement.fitted(16f / 9), placed.clip)
        assertEquals(at.width, placed.clip.width * placed.scale, 0.5f)
        assertFalse(placement.isFull)
    }

    @Test
    fun `however tall or wide its picture, it stays within its room`() = runBlocking {
        placement.expansion.snapTo(0f)
        for (ratio in listOf(0.2f, 0.4f, 9f / 16, 1f, 2.39f, 6f)) {
            placement.picture = { placement.fitted(ratio) }
            val at = placement.floating()
            assertTrue("$ratio", at.width > 0 && at.left >= room.left && at.top >= room.top && at.right <= room.right && at.bottom <= room.bottom)
        }
    }

    @Test
    fun `let go, it goes to the corner it was thrown toward, the other way round in a right-to-left language`() = runBlocking(Frames()) {
        placement.expansion.snapTo(0f)
        placement.settle(Velocity(9000f, -20000f))
        assertTrue((room.topRight - placement.floating().topRight).getDistance() < 1f)
        placement.isRtl = true
        assertTrue((room.topLeft - placement.floating().topLeft).getDistance() < 1f)
    }

    /** Resized by each of [by] in turn, held all along: whether it turned mini, or back, at each. */
    private suspend fun VideoPlacement.hold(vararg by: Float): List<Boolean> {
        beginResize()
        return by.map { resize(it) }
    }

    @Test
    fun `resized, it grows out of its corner and keeps its shape, and past its largest gives a little and comes back`() = runBlocking(Frames()) {
        placement.expansion.snapTo(0f)
        val first = placement.floating()
        placement.hold(1.2f)
        val larger = placement.floating()
        assertEquals(first.width * 1.2f, larger.width, 0.5f)
        assertEquals(16f / 9, larger.width / larger.height, 0.01f)
        assertTrue("its corner stays", (first.bottomLeft - larger.bottomLeft).getDistance() < 1f)

        placement.resize(100f)
        assertTrue("it gives", placement.floating().width > room.width)
        placement.endResize()
        assertEquals(room.width, placement.floating().width, 1f)
        assertEquals(room.left, placement.floating().left, 1f)
    }

    @Test
    fun `at its largest, as wide as its room, it is made smaller from the corner it is in, not the other`() = runBlocking(Frames()) {
        placement.expansion.snapTo(0f)
        placement.settle(Velocity(9000f, 0f))
        placement.hold(100f)
        placement.endResize()
        placement.hold(0.5f)
        assertEquals(room.right, placement.floating().right, 1f)
        placement.endResize()
        placement.drag(Offset(-room.width, 0f))
        placement.beginResize(isMoved = true)
        placement.endResize()
        assertEquals("moved across first, it belongs there", room.left, placement.floating().left, 1f)
    }

    @Test
    fun `small enough it turns mini, and back, under the fingers, once each way`() = runBlocking(Frames()) {
        placement.expansion.snapTo(0f)
        assertEquals(listOf(false, true, false, true, false), placement.hold(0.8f, 0.8f, 0.99f, 1.2f, 1.1f))
        assertFalse(placement.isMini)
        placement.endResize()
        assertTrue("it stays as it was made", placement.floating().width > placement.window.width * 0.3f)
    }

    @Test
    fun `let go mini it goes down to that, and pressed is as large as before it was resized`() = runBlocking(Frames()) {
        placement.expansion.snapTo(0f)
        placement.hold(1.3f)
        placement.endResize()
        val before = placement.floating()
        placement.hold(0.7f, 0.7f)
        val held = placement.floating()
        placement.endResize()
        val mini = placement.floating()
        assertTrue(placement.isMini && mini.width < held.width)
        assertTrue((before.bottomLeft - mini.bottomLeft).getDistance() < 1f)

        placement.open()
        assertFalse(placement.isMini)
        assertEquals(before.width, placement.floating().width, 1f)
    }

    @Test
    fun `let go past a side it is tucked away there, a strip of it left, and cannot be resized`() = runBlocking(Frames()) {
        placement.expansion.snapTo(0f)
        placement.tuckedStrip = 32f
        placement.drag(Offset(-400f, -300f))
        assertFalse(placement.isThrownOut(Velocity.Zero))
        placement.settle(Velocity(-3000f, 0f))
        assertTrue(placement.isTucked)
        val tucked = placement.floating()
        assertEquals(32f, tucked.right, 1f)
        assertEquals("as wide as a finger to touch", 48f, placement.touched(reach = 24f, finger = 48f).right, 1f)
        assertEquals(Offset.Zero, placement.pulledSides(tucked.topRight, reach = 24f))
        placement.hold(2f)
        assertEquals(tucked, placement.floating())

        placement.open()
        assertFalse(placement.isTucked)
        assertEquals(room.left, placement.floating().left, 1f)
    }

    @Test
    fun `thrown out at the foot it leaves, and the next video is back in its corner`() = runBlocking(Frames()) {
        placement.expansion.snapTo(0f)
        val corner = placement.floating()
        placement.drag(Offset(30f, corner.height))
        assertTrue(placement.isThrownOut(Velocity.Zero))
        placement.fall(Velocity(0f, 2000f))
        assertTrue(placement.floating().top > corner.bottom)
        placement.stand()
        assertEquals(corner, placement.floating())
    }

    @Test
    fun `pulled by the sides away from its corner alone, inside or a little outside`() = runBlocking {
        placement.expansion.snapTo(0f)
        val at = placement.floating()
        assertEquals("the top right, of one at the bottom left", Offset(1f, -1f), placement.pulledSides(at.topRight + Offset(10f, -10f), reach = 24f))
        assertEquals(Offset.Zero, placement.pulledSides(at.bottomLeft, reach = 24f))
        assertEquals(Offset.Zero, placement.pulledSides(at.center, reach = 24f))
        assertEquals(1.1f, pulledBy(Offset(at.width * 0.1f, 0f), Offset(1f, 0f), at.size), 0.001f)
    }

    @Test
    fun `out over other apps and back it goes on from where it was, to the same corner of the other room`() = runBlocking(Frames()) {
        placement.expansion.snapTo(0f)
        placement.settle(Velocity(9000f, 9000f))
        val inApp = placement.floating()
        val display = Rect(40f, 100f, 1040f, 2200f)
        placement.room = { display }
        placement.glideFrom(inApp)
        val out = placement.floating()
        assertTrue((display.bottomRight - out.bottomRight).getDistance() < 1f)
        assertEquals(inApp.size, out.size)
        placement.room = { room }
        placement.glideFrom(out)
        assertEquals(inApp, placement.floating())
    }

    @Test
    fun `its picture another shape, it is drawn in it at once, still in its corner`() = runBlocking {
        placement.expansion.snapTo(0f)
        placement.picture = { placement.fitted(9f / 16) }
        val at = placement.floating()
        assertEquals(9f / 16, at.width / at.height, 0.01f)
        assertTrue((room.bottomLeft - at.bottomLeft).getDistance() < 1f)
    }
}
