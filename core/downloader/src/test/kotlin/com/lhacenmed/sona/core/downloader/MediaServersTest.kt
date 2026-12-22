package com.lhacenmed.sona.core.downloader

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaServersTest {

    private val near = "rr5---sn-hxqpuxa-uobe.googlevideo.com"
    private val far = "rr2---sn-h5qzen7y.googlevideo.com"
    private fun stream(host: String, itag: Int = 140) = "https://$host/videoplayback?itag=$itag&mn=sn-hxqpuxa-uobe%2Csn-h5qzen7y&mvi=5&fvip=2&sig=a%3D%3D"

    /** Where [urls] are fetched from while [silent] servers do not answer. */
    private fun answering(vararg urls: String, silent: Set<String>) = runBlocking {
        answeringUrls(urls.toList(), onLog = {}) { host -> "timed out".takeIf { host in silent } }
    }

    @Test
    fun `a stream's other server is the one its link names, either way, the link kept as it is signed`() {
        assertEquals(stream(far), otherServerOf(stream(near)))
        assertEquals(stream(near), otherServerOf(stream(far)))
    }

    @Test
    fun `a link naming no other server has none`() {
        assertNull(otherServerOf("https://$near/videoplayback?mn=sn-hxqpuxa-uobe&mvi=5"))
        assertNull(otherServerOf("https://$near/videoplayback"))
        assertNull(otherServerOf("https://cdn.example/a.mp4?mn=a,b&mvi=1&fvip=2"))
        assertNull(otherServerOf(""))
    }

    @Test
    fun `streams move only from a silent server to one that answers`() {
        val sound = stream(near)
        val picture = stream(near, itag = 137)
        assertEquals(emptyMap<String, String>(), answering(sound, picture, silent = emptySet()))
        assertEquals(mapOf(sound to stream(far), picture to stream(far, itag = 137)), answering(sound, picture, silent = setOf(near)))
        assertEquals(emptyMap<String, String>(), answering(sound, silent = setOf(near, far)))
        assertEquals(mapOf(stream(far) to sound), answering(stream(far), silent = setOf(far)))
    }
}
