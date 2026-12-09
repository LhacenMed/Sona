package com.lhacenmed.sona.feature.update.push

import com.lhacenmed.sona.core.datastore.UpdateChannel
import org.junit.Assert.assertEquals
import org.junit.Test

class UpdatePushTest {

    @Test
    fun `topics are named as the release pipeline sends to them`() {
        // scripts/push-update.sh sends to updates-<channel>: a rename here must be made there too.
        assertEquals("updates-stable", UpdatePush.topicOf(UpdateChannel.STABLE))
        assertEquals("updates-artifact", UpdatePush.topicOf(UpdateChannel.ARTIFACT))
    }

    @Test
    fun `a stable follower hears releases, an artifact follower hears both, and nobody hears what they turned off`() {
        assertEquals(setOf("updates-stable"), UpdatePush.topicsFor(UpdateChannel.STABLE, isWanted = true))
        assertEquals(setOf("updates-stable", "updates-artifact"), UpdatePush.topicsFor(UpdateChannel.ARTIFACT, isWanted = true))
        assertEquals(emptySet<String>(), UpdatePush.topicsFor(UpdateChannel.ARTIFACT, isWanted = false))
    }
}
