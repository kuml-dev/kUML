package dev.kuml.io.xmi.reader

import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream

/** Stops reading after [max] bytes. The parser may wrap the failure, so [exceeded] tells what happened. */
internal class BoundedInputStream(
    delegate: InputStream,
    private val max: Long,
) : FilterInputStream(delegate) {
    private var count = 0L

    var exceeded = false
        private set

    private fun account(n: Long) {
        count += n
        if (count > max) {
            exceeded = true
            throw IOException("input is larger than $max bytes")
        }
    }

    override fun read(): Int {
        val b = super.read()
        if (b >= 0) account(1)
        return b
    }

    override fun read(
        b: ByteArray,
        off: Int,
        len: Int,
    ): Int {
        val n = super.read(b, off, len)
        if (n > 0) account(n.toLong())
        return n
    }

    override fun skip(n: Long): Long {
        val skipped = super.skip(n)
        if (skipped > 0) account(skipped)
        return skipped
    }

    override fun markSupported(): Boolean = false

    override fun mark(readlimit: Int) = Unit

    override fun reset() = throw IOException("mark/reset not supported")
}
