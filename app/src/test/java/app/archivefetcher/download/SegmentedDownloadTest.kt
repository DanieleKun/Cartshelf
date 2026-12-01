package app.archivefetcher.download

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SegmentedDownloadTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private val data = ByteArray(1_000_003) { (it * 31 + it / 7).toByte() }
    private val ranges = CopyOnWriteArrayList<String>()

    /** How the fake server behaves; changed by the tests. */
    @Volatile private var mode = Mode.Normal
    private val throttled = AtomicInteger()

    private enum class Mode { Normal, IgnoreRange, WrongTotal, Throttle, Forbidden, DropOnce }
    private val dropped = AtomicInteger()

    @Before
    fun start() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val header = request.getHeader("Range") ?: return MockResponse().setBody(Buffer().write(data))
                ranges += header
                val (from, to) = Regex("""bytes=(\d+)-(\d+)""").matchEntire(header)!!.destructured.let { it.component1().toInt() to it.component2().toInt() }
                return when (mode) {
                    Mode.IgnoreRange -> MockResponse().setBody(Buffer().write(data))
                    Mode.Forbidden -> MockResponse().setResponseCode(403)
                    Mode.Throttle -> if (throttled.getAndIncrement() < 2) {
                        MockResponse().setResponseCode(429).setHeader("Retry-After", "0")
                    } else slice(from, to, data.size)
                    Mode.WrongTotal -> slice(from, to, data.size + 1)
                    // The server closes the connection half way through one part, once.
                    Mode.DropOnce -> if (dropped.getAndIncrement() == 0) {
                        slice(from, to, data.size).setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
                    } else slice(from, to, data.size)
                    Mode.Normal -> slice(from, to, data.size)
                }
            }
        }
        server.start()
    }

    @After
    fun stop() = server.shutdown()

    private fun slice(from: Int, to: Int, total: Int) = MockResponse()
        .setResponseCode(206)
        .setHeader("Content-Range", "bytes $from-$to/$total")
        .setBody(Buffer().write(data, from, to - from + 1))

    private class FileSink(file: File) : SegmentSink {
        private val raf = RandomAccessFile(file, "rw")
        override fun write(position: Long, buffer: ByteArray, offset: Int, length: Int) {
            raf.channel.write(ByteBuffer.wrap(buffer, offset, length), position)
        }
        override fun flush() = raf.channel.force(false)
        override fun close() = raf.close()
    }

    private class Recorder : SegmentHooks {
        var durable: List<Long>? = null
        var waits = CopyOnWriteArrayList<Int?>()
        override fun statusError(response: Response): Exception = IllegalStateException("status ${response.code}")
        override fun throttledError(code: Int): Exception = IllegalStateException("throttled $code")
        override fun waiting(seconds: Int?) { waits += seconds }
        override fun progress(done: Long, perSecond: Long, durable: List<Long>?) {
            if (durable != null) this.durable = durable
        }
    }

    private suspend fun fetchInto(target: File, initial: List<Long>, hooks: SegmentHooks = Recorder(), shared: Int = 4) {
        FileSink(target).use { sink ->
            // No free shared connection is a semaphore whose only permit is already taken.
            val budget = if (shared == 0) Semaphore(1, acquiredPermits = 1) else Semaphore(shared)
            SegmentedDownload(OkHttpClient(), server.url("/file").toString(), data.size.toLong(), initial, sink, budget, hooks).run()
        }
    }

    @Test
    fun `a part whose connection drops half way is asked again from where it stopped`() = runBlocking {
        mode = Mode.DropOnce
        val target = folder.newFile("g.bin")
        fetchInto(target, SegmentedDownload.freshProgress())
        assertArrayEquals(data, target.readBytes())
        assertTrue(ranges.size > 4)
    }

    @Test
    fun `with no shared connection free the download still runs on its own one`() = runBlocking {
        val target = folder.newFile("i.bin")
        fetchInto(target, SegmentedDownload.freshProgress(), shared = 0)
        assertArrayEquals(data, target.readBytes())
    }

    @Test
    fun `dropped connections count as network trouble worth another try, a cancel does not`() {
        assertTrue(SegmentedDownload.isTransient(java.io.IOException("unexpected end of stream on https://ia800508.us.archive.org/...")))
        assertTrue(SegmentedDownload.isTransient(java.io.EOFException("connection closed before the end of the part")))
        assertFalse(SegmentedDownload.isTransient(java.io.IOException("Canceled")))
        assertFalse(SegmentedDownload.isTransient(SegmentsUnsupportedException("no ranges")))
    }

    @Test
    fun `the file arrives whole and identical over four connections`() = runBlocking {
        val target = folder.newFile("a.bin")
        val hooks = Recorder()
        fetchInto(target, SegmentedDownload.freshProgress(), hooks)
        assertArrayEquals(data, target.readBytes())
        assertEquals(4, ranges.size)
        assertEquals(listOf(250_001L, 250_001L, 250_001L, 250_000L), hooks.durable)
    }

    @Test
    fun `a resumed download asks only for what is missing`() = runBlocking {
        val target = folder.newFile("b.bin")
        // Parts 0 and 2 are already on disk.
        val size = 250_001
        RandomAccessFile(target, "rw").use { raf ->
            raf.seek(0); raf.write(data, 0, size)
            raf.seek(2L * size); raf.write(data, 2 * size, 1000)
        }
        fetchInto(target, listOf(size.toLong(), 0L, 1000L, 0L))
        assertArrayEquals(data, target.readBytes())
        assertEquals(setOf("bytes=${size}-${2 * size - 1}", "bytes=${2 * size + 1000}-${3 * size - 1}", "bytes=${3 * size}-${data.size - 1}"), ranges.toSet())
    }

    @Test
    fun `a server that ignores the range makes the caller fall back`() = runBlocking {
        mode = Mode.IgnoreRange
        val target = folder.newFile("c.bin")
        try {
            fetchInto(target, SegmentedDownload.freshProgress())
            fail("expected SegmentsUnsupportedException")
        } catch (e: SegmentsUnsupportedException) {
            assertNotNull(e.message)
        }
    }

    @Test
    fun `an answer about another file size is refused`() = runBlocking {
        mode = Mode.WrongTotal
        val target = folder.newFile("d.bin")
        try {
            fetchInto(target, SegmentedDownload.freshProgress())
            fail("expected SegmentMismatchException")
        } catch (e: SegmentMismatchException) {
            assertTrue(e.message.orEmpty().contains("unexpected range"))
        }
    }

    @Test
    fun `a server asking to slow down is obeyed and the download still completes`() = runBlocking {
        mode = Mode.Throttle
        val target = folder.newFile("e.bin")
        val hooks = Recorder()
        fetchInto(target, SegmentedDownload.freshProgress(), hooks)
        assertArrayEquals(data, target.readBytes())
        assertTrue(hooks.waits.any { it != null })
        assertEquals(null, hooks.waits.last())
    }

    @Test
    fun `a refused request is reported with the manager's own error`() = runBlocking {
        mode = Mode.Forbidden
        val target = folder.newFile("f.bin")
        try {
            fetchInto(target, SegmentedDownload.freshProgress())
            fail("expected an error")
        } catch (e: IllegalStateException) {
            assertEquals("status 403", e.message)
        }
        assertFalse(target.length() == data.size.toLong())
    }

    @Test
    fun `progress that can be believed is at least as long as the furthest written part`() {
        assertEquals(0L, SegmentedDownload.minimumLength(1000, listOf(0, 0, 0, 0)))
        assertEquals(250L + 10L, SegmentedDownload.minimumLength(1000, listOf(0, 10, 0, 0)))
        assertEquals(3 * 250L + 250L, SegmentedDownload.minimumLength(1000, listOf(0, 0, 0, 250)))
    }
}
