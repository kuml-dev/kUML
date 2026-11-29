package dev.kuml.ai.acp.transport

import dev.kuml.ai.acp.AcpProtocolException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration

/** A write did not complete: it timed out, or an earlier one was abandoned mid-line (stream no longer in sync). */
internal class TransportWriteException(
    val kind: Kind,
) : IOException("ACP write failed: $kind") {
    enum class Kind { TIMEOUT, ABORTED }
}

/** Newline-delimited JSON framing with a hard per-line byte limit. */
internal class LineFramedTransport(
    input: InputStream,
    private val output: OutputStream,
    private val maxLineBytes: Int,
    private val writeTimeout: Duration,
) : AutoCloseable {
    private val reader = BufferedInputStream(input, 8192)
    private val input: InputStream = input
    private val writeMutex = Mutex()
    private val poisoned = AtomicBoolean(false)
    private val writerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** `null` means EOF. Throws LINE_TOO_LONG as soon as the limit is exceeded, without buffering further. */
    suspend fun readLine(): String? = withContext(Dispatchers.IO) { readLineBlocking() }

    private fun readLineBlocking(): String? {
        val buffer = ByteArrayOutputStream(256)
        var count = 0
        while (true) {
            val b = reader.read()
            if (b < 0) return if (count == 0) null else buffer.toString(Charsets.UTF_8)
            if (b == '\n'.code) return buffer.toString(Charsets.UTF_8)
            count++
            if (count > maxLineBytes) throw AcpProtocolException(AcpProtocolException.Kind.LINE_TOO_LONG)
            buffer.write(b)
        }
    }

    /**
     * Writes one line. A blocking write cannot be interrupted, so the caller is released after [writeTimeout] (or on
     * cancellation) while the IO thread stays blocked. The transport is then poisoned: a half-written line makes the
     * stream unusable, and later writes fail immediately.
     */
    suspend fun writeLine(json: String) {
        require(!json.contains('\n')) { "framed message must not contain a newline" }
        val bytes = (json + "\n").toByteArray(Charsets.UTF_8)
        writeMutex.withLock {
            if (poisoned.get()) throw TransportWriteException(TransportWriteException.Kind.ABORTED)
            // The blocking write runs detached: withContext would wait for it even after cancellation or timeout,
            // so a stuck agent could hold the caller (and the whole shutdown) hostage.
            val done = CompletableDeferred<Unit>()
            writerScope.launch {
                try {
                    output.write(bytes)
                    output.flush()
                    done.complete(Unit)
                } catch (e: Throwable) {
                    done.completeExceptionally(e)
                }
            }
            try {
                withTimeout(writeTimeout) { done.await() }
            } catch (e: TimeoutCancellationException) {
                poisoned.set(true)
                throw TransportWriteException(TransportWriteException.Kind.TIMEOUT)
            } catch (e: CancellationException) {
                if (!done.isCompleted) poisoned.set(true)
                throw e
            }
        }
    }

    override fun close() {
        // output.close() flushes and can block behind a stuck writer; never wait for it.
        Thread({ runCatching { output.close() } }, "acp-transport-close").apply { isDaemon = true }.start()
        runCatching { input.close() }
    }
}
