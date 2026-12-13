package com.lhacenmed.sona.core.downloader

import com.lhacenmed.sona.core.downloader.DirectTransfer.PartRecord
import com.lhacenmed.sona.core.downloader.transfer.FilePart
import java.io.File
import java.io.IOException
import kotlin.random.Random
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HeldBytesTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val content = Random(7).nextBytes(1_000_000)

    /** A server of [served], answering ranges as [ranged] says, its ETag [etag] - and how many requests it took. */
    private class Server(val served: ByteArray, val ranged: Boolean = true, val etag: String? = "\"v2\"", val code: Int? = null) {
        var requests = 0
        val client: OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
            requests++
            val request = chain.request()
            val builder = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("")
            etag?.let { builder.header("ETag", it) }
            val range = request.header("Range")?.removePrefix("bytes=")?.split('-')?.map(String::toLong)
            when {
                code != null -> builder.code(code).body(ByteArray(0).toResponseBody())
                !ranged || range == null -> builder.code(200).body(served.toResponseBody("video/mp4".toMediaType()))
                range[0] >= served.size -> builder.code(416).body(ByteArray(0).toResponseBody())
                else -> {
                    val end = minOf(range[1], served.size - 1L)
                    builder.code(206).header("Content-Range", "bytes ${range[0]}-$end/${served.size}")
                        .body(served.copyOfRange(range[0].toInt(), end.toInt() + 1).toResponseBody("video/mp4".toMediaType()))
                }
            }.build()
        }.build()
    }

    private fun held(bytes: Int): File = folder.newFile().apply { writeBytes(content.copyOf(bytes)) }

    @Test
    fun `a file paused far into it is the one a new link to it serves`() {
        val server = Server(content)
        val served = server.client.sameBytes("https://cdn.example/v/a.mp4?t=new", emptyMap(), held(800_000), listOf(0L until 800_000), null)
        assertEquals("\"v2\"", served?.validator)
        assertEquals("both ends asked for, alone", 2, server.requests)
    }

    @Test
    fun `a file changed on its site is not carried on, even at its very end`() {
        val changed = content.copyOf().also { it[799_999] = (it[799_999] + 1).toByte() }
        assertNull(Server(changed).client.sameBytes("https://cdn.example/a.mp4", emptyMap(), held(800_000), listOf(0L until 800_000), null))
    }

    @Test
    fun `a file of another size is another file, its bytes alike or not`() {
        val longer = content + ByteArray(10)
        assertNull(Server(longer).client.sameBytes("https://cdn.example/a.mp4", emptyMap(), held(800_000), listOf(0L until 800_000), totalBytes = 1_000_000))
    }

    @Test
    fun `a file whole is the same only where its site's is no larger`() {
        assertNull(Server(content).client.sameBytes("https://cdn.example/a.mp4", emptyMap(), held(800_000), listOf(0L until 800_000), totalBytes = 800_000))
    }

    @Test
    fun `a site that will not send a range proves nothing`() {
        assertNull(Server(content, ranged = false).client.sameBytes("https://cdn.example/a.mp4", emptyMap(), held(800_000), listOf(0L until 800_000), null))
    }

    @Test
    fun `a link refused proves nothing, one whose server fails cannot be asked`() {
        assertNull(Server(content, code = 403).client.sameBytes("https://cdn.example/a.mp4", emptyMap(), held(800_000), listOf(0L until 800_000), null))
        val failed = runCatching { Server(content, code = 503).client.sameBytes("https://cdn.example/a.mp4", emptyMap(), held(800_000), listOf(0L until 800_000), null) }
        assertTrue(failed.exceptionOrNull() is IOException)
    }

    @Test
    fun `a file fetched in parts is compared where its parts have got to`() {
        val file = folder.newFile().apply { writeBytes(ByteArray(1_000_000)) }
        java.io.RandomAccessFile(file, "rw").use { it.write(content, 0, 300_000); it.seek(500_000); it.write(content, 500_000, 200_000) }
        val ranges = listOf(0L until 300_000, 500_000L until 700_000)
        assertNotNull(Server(content).client.sameBytes("https://cdn.example/a.zip", emptyMap(), file, ranges, totalBytes = 1_000_000))
    }

    @Test
    fun `a direct download's folder holds what its record says its parts have got to`() {
        val workspace = folder.newFolder()
        File(workspace, DIRECT_PART_NAME).writeBytes(ByteArray(1_000_000))
        val record = PartRecord("file", 1_000_000, "\"v1\"", listOf(FilePart(0, 499_999, 300_000), FilePart(500_000, 999_999, 500_000)))
        File(workspace, DIRECT_RECORD_NAME).writeText(record.toJson())
        val stream = heldStreamsIn(workspace).single()
        assertEquals(listOf(0L until 300_000), stream.ranges)
        assertEquals(1_000_000L, stream.totalBytes)
        assertEquals(2, stream.files.size)
    }

    @Test
    fun `a record claiming more than the disk kept holds nothing`() {
        val workspace = folder.newFolder()
        File(workspace, DIRECT_PART_NAME).writeBytes(ByteArray(100))
        File(workspace, DIRECT_RECORD_NAME).writeText(PartRecord("file", 1_000, null, listOf(FilePart(0, 999, 500))).toJson())
        assertTrue(heldStreamsIn(workspace).isEmpty())
    }

    @Test
    fun `yt-dlp's streams are held whole or growing - the whole where both are there - and nothing else is`() {
        val workspace = folder.newFolder()
        File(workspace, "Film [x].f137.mp4.part").writeBytes(ByteArray(10))
        File(workspace, "Film [x].f137.mp4").writeBytes(ByteArray(40))
        File(workspace, "Film [x].f140.m4a.part").writeBytes(ByteArray(20))
        File(workspace, "Film [x].en.vtt").writeBytes(ByteArray(5))
        File(workspace, "media").writeText("Youtube:x")
        val streams = heldStreamsIn(workspace).associateBy { it.name }
        assertEquals(setOf("Film [x].f137.mp4", "Film [x].f140.m4a"), streams.keys)
        assertEquals(40L, streams.getValue("Film [x].f137.mp4").totalBytes)
        assertNull(streams.getValue("Film [x].f140.m4a").totalBytes)
    }

    @Test
    fun `a stream of any container yt-dlp writes is held - never one dropped as it is taken over`() {
        val workspace = folder.newFolder()
        listOf("a.f1.m4v.part", "a.f2.mka", "a.f3.wmv.part", "a.f4.weba").forEach { File(workspace, it).writeBytes(ByteArray(1)) }
        assertEquals(4, heldStreamsIn(workspace).size)
    }

    @Test
    fun `a stream is of the format its name names, else the only one fetched in one piece`() {
        val formats = listOf(format("137", "mp4"), format("140", "m4a"), format("hls-1", "mp4", direct = false))
        val info = info(formats)
        val stream = { name: String -> heldStreamsIn(folder.newFolder().apply { File(this, name).writeBytes(ByteArray(1)) }).single() }
        assertEquals("140", stream("a.f140.m4a.part").formatIn(info)?.id)
        assertEquals("140", stream("a.m4a.part").formatIn(info)?.id)
        assertNull("two in one piece of its extension: not to be told", stream("a.mp4.part").formatIn(info(formats + format("22", "mp4"))))
        assertNull("one yt-dlp assembles from pieces", stream("a.fhls-1.mp4.part").formatIn(info))
        assertEquals("file", stream("[Site]Film.mp4.part").formatIn(info(listOf(format("file", "mp4"))))?.id)
    }

    @Test
    fun `a link is to the same file by its path and name, whatever its host and signature`() {
        val before = "https://egy51.example.cc/v/02/00108/3y21/[Cimawbas]The_Handmaiden_2016.mp4?t=038d&s=1797125389&e=43200"
        val after = "https://egy51.example.cc/v/02/00108/3y21/[Cimawbas]The_Handmaiden_2016.mp4?t=uf5D&s=1797169121&e=43200"
        assertTrue(namesSameFile(before, after))
        assertTrue(namesSameFile(before, after.replace("egy51.", "egy52.")))
        assertFalse(namesSameFile(before, after.replace("2016.mp4", "2017.mp4")))
        assertFalse("a page, not a file", namesSameFile("https://youtube.com/watch?v=a", "https://youtube.com/watch?v=b"))
    }

    @Test
    fun `media is known by its site and id - a playlist is not one`() {
        assertEquals("Youtube:abc", mediaKeyOf(info(emptyList(), id = "abc")))
        assertNull(mediaKeyOf(info(emptyList(), id = null)))
        assertNull(mediaKeyOf(info(emptyList(), id = "abc").copy(entries = emptyList())))
    }

    private fun format(id: String, extension: String, direct: Boolean = true) = MediaFormat(
        id = id, extension = extension, height = null, fps = null, videoCodec = null, audioCodec = "aac", bitrateKbps = null,
        sizeBytes = null, isSizeApproximate = true, directUrl = "https://cdn.example/$id".takeIf { direct }, headers = emptyMap(),
    )

    private fun info(formats: List<MediaFormat>, id: String? = "abc") = MediaInfo(
        id = id, title = "Film", uploader = null, durationSeconds = null, thumbnailUrl = null, site = "Youtube", formats = formats,
        entries = null, track = null, artist = null, year = null, chaptersJson = null,
    )
}
