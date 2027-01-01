package com.lhacenmed.sona.feature.settings.storage

import com.lhacenmed.sona.feature.download.UnfinishedDownload
import kotlin.time.Duration.Companion.days
import org.junit.Assert.assertEquals
import org.junit.Test

class StorageTest {

    @Test
    fun `only downloads standing still for over a week are picked to go`() {
        val now = 100.days.inWholeMilliseconds
        fun stopped(id: Long, daysAgo: Int) = UnfinishedDownload(id, "$id", bytes = 1, fetchedAt = now - daysAgo.days.inWholeMilliseconds)
        assertEquals(setOf(3L), listOf(stopped(1, 0), stopped(2, 7), stopped(3, 38)).old(now))
    }

    @Test
    fun `what is counted nowhere else is the rest, never less than nothing`() {
        val use = StorageUse(100, 10, 20, 5, 5, 20, 10, 10)
        assertEquals(20, use.otherBytes)
        assertEquals(0, use.copy(totalBytes = 50).otherBytes)
    }
}
