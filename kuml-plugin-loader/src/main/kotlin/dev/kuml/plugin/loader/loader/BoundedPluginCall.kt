package dev.kuml.plugin.loader.loader

import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Runs plugin code on its own daemon thread and waits at most `timeout`. The thread cannot be stopped, only
 * interrupted: code that ignores the interrupt keeps running until the process ends.
 *
 * Not a `FutureTask`: its `ExecutionException` calls `toString()` of the throwable, which is plugin code.
 */
internal object BoundedPluginCall {
    class TimedOut : Exception()

    /**
     * The value of [block], or what it threw, unchanged. The caller can tell its own interruption from an
     * [InterruptedException] thrown by the plugin: only the former is thrown by this function.
     *
     * @param loader context class loader of the new thread, if it is a plugin class loader
     * @throws TimedOut             if [block] did not finish in time; its thread was interrupted
     * @throws InterruptedException if the calling thread was interrupted while it waited
     */
    fun <T> run(
        threadName: String,
        loader: ClassLoader?,
        timeout: Duration,
        block: () -> T,
    ): Result<T> {
        var outcome: Result<T>? = null
        val done = CountDownLatch(1)
        val thread =
            Thread(
                {
                    try {
                        outcome = Result.success(withPluginContext(loader = loader) { block() })
                    } catch (t: Throwable) {
                        outcome = Result.failure(t)
                    } finally {
                        done.countDown()
                    }
                },
                threadName,
            ).apply { isDaemon = true }
        thread.start()
        val finished =
            try {
                done.await(timeout.toNanos(), TimeUnit.NANOSECONDS)
            } catch (e: InterruptedException) {
                thread.interrupt()
                throw e
            }
        if (!finished) {
            thread.interrupt()
            throw TimedOut()
        }
        // The latch makes the write of the other thread visible.
        return checkNotNull(outcome) { "the plugin call ended without a result" }
    }
}
