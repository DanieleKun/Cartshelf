package app.archivefetcher.download

import app.archivefetcher.data.awaitResponse
import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLongArray
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** Where the parts of a file are written. Positions are absolute and calls may come from several threads at once. */
interface SegmentSink : Closeable {
    fun write(position: Long, buffer: ByteArray, offset: Int, length: Int)

    /** Pushes what was written to the storage, so progress recorded after this call survives a crash. */
    fun flush()
}

/** Ranged downloads into one file cannot be used here (the server ignores ranges, or the folder cannot seek). */
class SegmentsUnsupportedException(reason: String) : IOException(reason)

/** The server's answer does not describe the part that was asked for: the file changed, or the range is wrong. */
class SegmentMismatchException(reason: String) : IOException(reason)

/** What the download manager provides: texts for errors, and a place to record progress. */
interface SegmentHooks {
    fun statusError(response: Response): Exception
    fun throttledError(code: Int): Exception

    /** A back-off is in progress for [seconds]; null when it is over. */
    fun waiting(seconds: Int?)

    /** [durable] is set when the listed progress is safely on the storage, and is what a restart resumes from. */
    fun progress(done: Long, perSecond: Long, durable: List<Long>?)
}

private class ThrottledException(val code: Int, val retryAfterSeconds: Long?) : IOException("throttled")

/**
 * Downloads one big file over several connections at once, each fetching its own part with a `Range` request and
 * writing it at its place in the same file. Internet Archive limits the speed of each connection, so a few of them
 * together are several times faster than one.
 *
 * The file is cut in [initial].size parts of equal size; [initial] says how many bytes of each are already done.
 * Every download always has one connection of its own, so it starts at once; the extra ones come from [budget],
 * shared by all downloads, and only while some are free. Fewer are used after the server says "slow down"
 * (429/503). A part whose connection drops is asked again from where it stopped, a few times, without stopping the
 * others. Anything else ends the run with an exception and the recorded progress, so the caller can resume or fall
 * back to a single connection.
 */
class SegmentedDownload(
    private val client: OkHttpClient,
    private val url: String,
    private val total: Long,
    initial: List<Long>,
    private val sink: SegmentSink,
    private val budget: Semaphore,
    private val hooks: SegmentHooks,
) {
    private val count = initial.size
    private val segmentSize = (total + count - 1) / count
    private val written = AtomicLongArray(count).also { array ->
        for (i in 0 until count) array.set(i, initial[i].coerceIn(0L, lengthOf(i)))
    }
    private val active: MutableSet<Call> = ConcurrentHashMap.newKeySet()

    private fun startOf(i: Int): Long = i * segmentSize
    private fun lengthOf(i: Int): Long = max(0L, min(total, (i + 1L) * segmentSize) - i * segmentSize)
    private fun doneNow(): Long = (0 until count).sumOf { written.get(it) }

    /** Interrupts the requests in flight; used when the download is paused or cancelled. */
    fun cancelAll() {
        active.forEach { it.cancel() }
    }

    /** Returns when every part is complete; the last progress recorded is then also on the storage. */
    suspend fun run(connections: Int = MAX_PARALLEL) {
        var width = connections.coerceIn(1, count)
        var throttles = 0
        try {
            coroutineScope {
                hooks.progress(doneNow(), 0, null)
                val reporter = launch(Dispatchers.IO) { report() }
                try {
                    while (true) {
                        // Extra connections are taken only if free right now: a download never waits for them.
                        val extra = (1 until width).count { budget.tryAcquire() }
                        try {
                            pass(1 + extra)
                            break
                        } catch (e: ThrottledException) {
                            if (++throttles > MAX_THROTTLES) throw hooks.throttledError(e.code)
                            width = max(1, width / 2)
                            val seconds = (e.retryAfterSeconds ?: (BACKOFF_SECONDS shl (throttles - 1))).coerceIn(0L, MAX_WAIT_SECONDS)
                            hooks.waiting(seconds.toInt())
                            delay(seconds * 1000)
                            hooks.waiting(null)
                        } finally {
                            repeat(extra) { budget.release() }
                        }
                    }
                } finally {
                    reporter.cancel()
                }
            }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { hooks.progress(doneNow(), 0, checkpoint()) }
        }
        if ((0 until count).any { written.get(it) != lengthOf(it) }) throw EOFException("the download ended before the whole file arrived")
    }

    /** One round: [width] workers take the unfinished parts one after the other. */
    private suspend fun pass(width: Int) {
        val pending = (0 until count).filter { written.get(it) < lengthOf(it) }
        if (pending.isEmpty()) return
        val queue = Channel<Int>(Channel.UNLIMITED).also { channel ->
            pending.forEach { channel.trySend(it) }
            channel.close()
        }
        val failure = AtomicReference<Throwable?>(null)
        supervisorScope {
            repeat(min(width, pending.size)) {
                launch(Dispatchers.IO) {
                    for (part in queue) {
                        if (failure.get() != null) break
                        try {
                            fetchWithRetries(part, failure)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            // The first failure is the one reported; it also frees the workers blocked on a read.
                            if (failure.compareAndSet(null, e)) cancelAll()
                            break
                        }
                    }
                }
            }
        }
        failure.get()?.let { throw it }
    }

    /**
     * Fetches a part, asking again from where it stopped when the connection drops (servers close idle or busy
     * connections, which OkHttp reports as "unexpected end of stream"). Stops retrying once another part failed.
     */
    private suspend fun fetchWithRetries(part: Int, failure: AtomicReference<Throwable?>) {
        var attempt = 0
        while (true) {
            try {
                fetch(part)
                return
            } catch (e: IOException) {
                if (!isTransient(e) || failure.get() != null || ++attempt > PART_RETRIES) throw e
                currentCoroutineContext().ensureActive()
                delay(PART_BACKOFF_MS * attempt)
            }
        }
    }

    private suspend fun fetch(part: Int) {
        val from = startOf(part) + written.get(part)
        val to = startOf(part) + lengthOf(part) - 1
        if (from > to) return
        val call = client.newCall(Request.Builder().url(url).header("Range", "bytes=$from-$to").build())
        active.add(call)
        try {
            call.awaitResponse().use { response -> receive(part, response, from, to) }
        } finally {
            active.remove(call)
        }
    }

    private suspend fun receive(part: Int, response: Response, from: Long, to: Long) {
        when (response.code) {
            206 -> Unit
            429, 503 -> throw ThrottledException(response.code, response.header("Retry-After")?.toLongOrNull())
            200 -> throw SegmentsUnsupportedException("the server ignored the byte range")
            416 -> throw SegmentMismatchException("byte range not satisfiable")
            else -> throw hooks.statusError(response)
        }
        val range = CONTENT_RANGE.matchEntire(response.header("Content-Range").orEmpty().trim())
            ?: throw SegmentMismatchException("missing Content-Range")
        val (first, last, size) = range.destructured
        if (first.toLong() != from || last.toLong() != to || (size != "*" && size.toLong() != total)) {
            throw SegmentMismatchException("unexpected range $first-$last/$size")
        }
        val body = response.body ?: throw IOException("empty response")
        val buffer = ByteArray(BUFFER_SIZE)
        var position = from
        body.byteStream().use { input ->
            while (position <= to) {
                val read = input.read(buffer)
                if (read < 0) break
                currentCoroutineContext().ensureActive()
                // A server must not send more than asked; whatever it adds is dropped.
                val take = min(read.toLong(), to + 1 - position).toInt()
                sink.write(position, buffer, 0, take)
                position += take
                written.set(part, position - startOf(part))
            }
        }
        if (position <= to) throw EOFException("connection closed before the end of the part")
    }

    /** Reports the progress and the speed a few times a second, and makes it durable every few seconds. */
    private suspend fun report() {
        var lastDone = doneNow()
        var lastTime = System.nanoTime()
        var lastCheckpoint = lastTime
        while (true) {
            delay(PROGRESS_MS)
            val now = System.nanoTime()
            val done = doneNow()
            val speed = (done - lastDone) * 1_000_000_000L / max(1L, now - lastTime)
            lastDone = done
            lastTime = now
            val durable = if (now - lastCheckpoint >= CHECKPOINT_NS) checkpoint().also { lastCheckpoint = now } else null
            hooks.progress(done, speed, durable)
        }
    }

    /** The progress, taken before the flush so that everything it lists is on the storage once the flush returns. */
    private fun checkpoint(): List<Long> {
        val snapshot = List(count) { written.get(it) }
        runCatching { sink.flush() }
        return snapshot
    }

    companion object {
        const val SEGMENTS = 4
        const val MAX_PARALLEL = 4

        /** Connections beyond the first one of each download, shared by all of them. */
        const val SHARED_EXTRA_CONNECTIONS = 6

        private const val PART_RETRIES = 4
        private const val PART_BACKOFF_MS = 2000L

        /**
         * Network trouble that asking again usually fixes: a timeout, a dropped or reset connection, a response that
         * stopped early ("unexpected end of stream"), a lookup that failed for a moment.
         */
        fun isTransient(e: IOException): Boolean {
            if (e is SegmentsUnsupportedException || e is SegmentMismatchException || e is ThrottledException) return false
            if (e is java.net.SocketTimeoutException || e is java.net.SocketException || e is EOFException ||
                e is javax.net.ssl.SSLException || e is java.net.UnknownHostException || e is java.net.ProtocolException
            ) {
                return true
            }
            return e.message.orEmpty().contains("unexpected end of stream", ignoreCase = true) || e.cause is EOFException
        }

        /** Smaller files are not worth the extra requests. */
        const val MIN_BYTES = 32L * 1024 * 1024

        private const val MAX_THROTTLES = 4
        private const val BACKOFF_SECONDS = 5L
        private const val MAX_WAIT_SECONDS = 120L
        private const val BUFFER_SIZE = 64 * 1024
        private const val PROGRESS_MS = 300L
        private const val CHECKPOINT_NS = 2_000_000_000L
        private val CONTENT_RANGE = Regex("""bytes (\d+)-(\d+)/(\d+|\*)""")

        fun freshProgress(): List<Long> = List(SEGMENTS) { 0L }

        /** The size the file must at least have for [done] to be believable. */
        fun minimumLength(total: Long, done: List<Long>): Long {
            if (done.isEmpty()) return 0L
            val size = (total + done.size - 1) / done.size
            return done.indices.maxOf { i -> if (done[i] > 0) i * size + done[i] else 0L }
        }
    }
}
