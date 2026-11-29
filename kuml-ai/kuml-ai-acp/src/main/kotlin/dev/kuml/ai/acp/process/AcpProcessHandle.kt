package dev.kuml.ai.acp.process

import dev.kuml.ai.acp.AcpAgentConfig
import io.github.oshai.kotlinlogging.KotlinLogging
import java.util.concurrent.TimeUnit
import kotlin.time.Duration

private val logger = KotlinLogging.logger {}

/** Owns the agent process. Starts it without a shell and kills the whole process tree on close. */
internal class AcpProcessHandle private constructor(
    val process: Process,
) : AutoCloseable {
    private val stderrTail = ByteArray(STDERR_TAIL_BYTES)
    private var stderrBytes = 0L
    private val shutdownHook = Thread({ destroyTree() }, "acp-agent-shutdown")

    @Volatile private var closed = false

    init {
        val drain =
            Thread({
                // stderr may contain tokens: kept in a small ring buffer, never logged (only its size).
                runCatching {
                    val buf = ByteArray(1024)
                    process.errorStream.use { s ->
                        while (true) {
                            val n = s.read(buf)
                            if (n < 0) break
                            synchronized(stderrTail) {
                                for (i in 0 until n) stderrTail[((stderrBytes + i) % STDERR_TAIL_BYTES).toInt()] = buf[i]
                                stderrBytes += n
                            }
                        }
                    }
                }
            }, "acp-agent-stderr")
        drain.isDaemon = true
        drain.start()
        runCatching { Runtime.getRuntime().addShutdownHook(shutdownHook) }
    }

    val isAlive: Boolean get() = process.isAlive

    fun exitCodeOrNull(): Int? = if (process.isAlive) null else process.exitValue()

    /** Waits briefly for the exit so a crash can be reported with its exit code. */
    fun awaitExitCode(timeout: Duration): Int? =
        if (process.waitFor(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)) process.exitValue() else null

    fun stderrByteCount(): Long = synchronized(stderrTail) { stderrBytes }

    fun close(grace: Duration) {
        if (closed) return
        closed = true
        val descendants = runCatching { process.descendants().toList() }.getOrDefault(emptyList())
        // Closing stdin can block for good (it takes the lock a stuck writer holds), so it never runs on this thread:
        // the kill sequence below must be reached even if the agent has stopped reading.
        closeStdinDetached()
        val graceMs = grace.inWholeMilliseconds
        if (!process.waitFor(graceMs, TimeUnit.MILLISECONDS)) {
            process.destroy()
            if (!process.waitFor(graceMs, TimeUnit.MILLISECONDS)) process.destroyForcibly().waitFor(graceMs, TimeUnit.MILLISECONDS)
        }
        descendants.forEach { runCatching { it.destroyForcibly() } }
        runCatching { process.descendants().forEach { it.destroyForcibly() } }
        runCatching { Runtime.getRuntime().removeShutdownHook(shutdownHook) }
        logger.debug { "ACP agent process closed, stderr bytes: ${stderrByteCount()}" }
    }

    override fun close() = close(DEFAULT_GRACE)

    private fun closeStdinDetached() {
        Thread({ runCatching { process.outputStream.close() } }, "acp-agent-stdin-close").apply { isDaemon = true }.start()
    }

    private fun destroyTree() {
        runCatching { process.descendants().forEach { it.destroyForcibly() } }
        runCatching { process.destroyForcibly() }
    }

    companion object {
        private const val STDERR_TAIL_BYTES = 16 * 1024
        private val DEFAULT_GRACE = Duration.parse("3s")

        fun start(config: AcpAgentConfig): AcpProcessHandle {
            val builder = ProcessBuilder(config.command)
            builder.directory(config.workingDirectory.toFile())
            // The parent environment is inherited on purpose (agents such as Claude Code need their login); never logged.
            builder.environment().putAll(config.environment)
            builder.redirectErrorStream(false)
            return AcpProcessHandle(builder.start())
        }
    }
}
