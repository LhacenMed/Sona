package com.lhacenmed.sona.core.downloader.transfer

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The file fetched over a server of this device's own, which holds each connection to a speed, or cuts it off. */
class PartsTransferTest {

    private val served = Random(7).nextBytes(12 * 1024 * 1024 + 123)
    private val file = File.createTempFile("parts", null)
    private val threads = Executors.newCachedThreadPool()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { executor = threads }
    private val open = AtomicInteger()
    private val mostOpen = AtomicInteger()

    @After
    fun stop() {
        server.stop(0)
        threads.shutdownNow()
        file.delete()
    }

    /** Serves the file, a [pauseMs] between each 64 KB of an answer; [taken] at once at most; every [cutEvery]th answer cut off half way. */
    private fun serve(pauseMs: Long = 0, taken: Int = Int.MAX_VALUE, cutEvery: Int = 0) {
        val asked = AtomicInteger()
        server.createContext("/file") { exchange ->
            val now = open.incrementAndGet()
            mostOpen.accumulateAndGet(now, ::maxOf)
            try {
                if (now > taken) return@createContext exchange.sendResponseHeaders(503, -1)
                val (from, to) = exchange.requestHeaders.getFirst("Range").removePrefix("bytes=").split('-').map(String::toInt)
                val isCut = cutEvery > 0 && asked.incrementAndGet() % cutEvery == 0
                exchange.responseHeaders.add("Content-Range", "bytes $from-$to/${served.size}")
                exchange.sendResponseHeaders(206, (to - from + 1).toLong())
                val end = if (isCut) from + (to - from) / 2 else to + 1
                for (at in from until end step 64 * 1024) {
                    exchange.responseBody.write(served, at, minOf(64 * 1024, end - at))
                    if (pauseMs > 0) Thread.sleep(pauseMs)
                }
            } catch (_: IOException) {
                // The client had all it wanted of this answer.
            } finally {
                open.decrementAndGet()
                exchange.close()
            }
        }
        server.start()
    }

    private fun fetch(parts: FileParts = FileParts(listOf(FilePart(0, served.size - 1L)))) = runBlocking {
        val client = OkHttpClient.Builder().connectionPool(ConnectionPool(64, 1, java.util.concurrent.TimeUnit.MINUTES)).build()
        RandomAccessFile(file, "rw").use { output ->
            output.setLength(served.size.toLong())
            client.fetchParts(RangedFile("http://127.0.0.1:${server.address.port}/file", emptyMap(), served.size.toLong(), null), parts, output.channel, throttler = null) {}
        }
        client.connectionPool.evictAll()
    }

    @Test
    fun `a file comes whole over many connections, each held to a speed`() {
        serve(pauseMs = 20)
        fetch()
        assertArrayEquals(served, file.readBytes())
        assertTrue("$mostOpen at once", mostOpen.get() >= FIRST_CONNECTIONS)
    }

    @Test
    fun `connections cut off half way are taken up again, no byte lost or doubled`() {
        serve(cutEvery = 3)
        fetch()
        assertArrayEquals(served, file.readBytes())
    }

    @Test
    fun `a site that takes few connections serves the file over those`() {
        serve(pauseMs = 1, taken = 2)
        fetch()
        assertArrayEquals(served, file.readBytes())
    }

    @Test
    fun `a file is carried on from what was held of it, the rest alone fetched`() {
        val half = served.size / 2L
        serve()
        RandomAccessFile(file, "rw").use { it.write(served, 0, half.toInt()) }
        val parts = FileParts(listOf(FilePart(0, served.size - 1L, half)))
        assertEquals(half, parts.doneBytes)
        fetch(parts)
        assertArrayEquals(served, file.readBytes())
    }

    @Test
    fun `more connections are opened only while they make it faster`() {
        val perConnection = ConnectionGrowth().apply { repeat(60) { measured(200_000L * count) } }
        assertEquals(MAX_CONNECTIONS, perConnection.count)
        // The first more are always tried: it cannot be told before whether they help.
        val fullLine = ConnectionGrowth().apply { repeat(60) { measured(5_000_000L) } }
        assertEquals(2 * FIRST_CONNECTIONS, fullLine.count)
    }
}
