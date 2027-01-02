package dev.kuml.render.smil

import dev.kuml.runtime.TraceEntry
import dev.kuml.runtime.TraceFile
import dev.kuml.runtime.loadTrace
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files
import kotlin.concurrent.thread

/**
 * Tests for [TraceFileLoader].
 *
 * V3.1.31 — STM + Activity SMIL Renderers
 */
class TraceFileLoaderTest :
    FunSpec({

        // ── (1) Loads a valid kuml.trace.v1 JSON resource into TraceFile with expected entry count ──

        test("loads valid kuml.trace.v1 JSON from file with expected entry count") {
            val url = TraceFileLoaderTest::class.java.getResource("/dev/kuml/render/smil/sample-trace.json")
            requireNotNull(url) { "sample-trace.json test resource not found" }
            val file = File(url.toURI())

            val result = TraceFileLoader.load(file = file)

            result.schema shouldBe TraceFile.SCHEMA
            result.modelId shouldBe "test-model"
            result.entries.size shouldBe 3
            val entered = result.entries.filterIsInstance<TraceEntry.StateEntered>()
            entered.size shouldBe 2
            entered[0].vertexId shouldBe "stateA"
            entered[1].vertexId shouldBe "stateB"
        }

        // ── (2) Rejects a file larger than maxBytes ──

        test("rejects a file larger than maxBytes with IllegalArgumentException") {
            val bigFile =
                File.createTempFile("kuml-trace-test", ".json").also {
                    it.writeText("{\"schema\":\"kuml.trace.v1\",\"entries\":[]}")
                    it.deleteOnExit()
                }

            shouldThrow<IllegalArgumentException> {
                TraceFileLoader.load(file = bigFile, maxBytes = 5L) // very small cap
            }
        }

        // ── (3) Rejects malformed JSON with a clean message that does NOT echo raw file bytes ──

        test("rejects malformed JSON with a clean message that does not echo raw file bytes") {
            val malformed =
                File.createTempFile("kuml-trace-malformed", ".json").also {
                    it.writeText("""{"schema":"kuml.trace.v1","entries": [INVALID_JSON_HERE]}""")
                    it.deleteOnExit()
                }

            val ex =
                shouldThrow<IllegalArgumentException> {
                    TraceFileLoader.load(file = malformed)
                }

            // Message must not echo raw file content (the invalid tokens)
            ex.message shouldNotContain "INVALID_JSON_HERE"
            // Message must give useful context
            ex.message shouldContain malformed.name
        }

        // ── (4) Rejects wrong schema string ──

        test("rejects wrong schema string with IllegalArgumentException") {
            val wrongSchema =
                File.createTempFile("kuml-trace-wrongschema", ".json").also {
                    it.writeText("""{"schema":"kuml.events.v1","entries":[]}""")
                    it.deleteOnExit()
                }

            val ex =
                shouldThrow<IllegalArgumentException> {
                    TraceFileLoader.load(file = wrongSchema)
                }

            ex.message shouldContain "kuml.events.v1"
            ex.message shouldContain TraceFile.SCHEMA
        }

        fun tempTrace(bytes: ByteArray): File =
            File.createTempFile("kuml-trace-test", ".json").also {
                it.writeBytes(bytes)
                it.deleteOnExit()
            }

        fun tempTrace(content: String): File = tempTrace(bytes = content.toByteArray())

        fun messageOf(
            file: File,
            maxBytes: Long = TraceFileLoader.DEFAULT_MAX_BYTES,
        ): String =
            shouldThrow<IllegalArgumentException> {
                TraceFileLoader.load(file = file, maxBytes = maxBytes)
            }.message.orEmpty()

        /** A valid trace whose `payload` makes the whole document [depth] levels deep (4 levels are the frame). */
        fun nestedTrace(depth: Int): String {
            val arrays = depth - 4
            return """{"schema":"kuml.trace.v1","entries":[{"type":"EventReceived","seqNo":0,"timestamp":"t",""" +
                """"eventName":"e","payload":{"a":""" + "[".repeat(arrays) + "]".repeat(arrays) + "}}]}"
        }

        test("error messages carry neither the content nor the absolute path") {
            val file = tempTrace(content = "TOPSECRETpassword=1")

            val message = messageOf(file = file)

            message shouldContain file.name
            message shouldNotContain "TOPSECRET"
            message shouldNotContain file.absolutePath
        }

        test("an unknown schema string is not repeated") {
            val message = messageOf(file = tempTrace(content = """{"schema":"TOPSECRET","entries":[]}"""))

            message shouldNotContain "TOPSECRET"
            message shouldContain "unsupported schema"
            message shouldContain TraceFile.SCHEMA
        }

        test("rejects an empty and a binary file") {
            listOf(ByteArray(0), ByteArray(256) { it.toByte() }).forEach { bytes ->
                messageOf(file = tempTrace(bytes = bytes)) shouldContain "not a valid kuml.trace.v1"
            }
        }

        test("loads a file of exactly maxBytes and rejects one byte more") {
            val content = """{"schema":"kuml.trace.v1","entries":[]}"""
            val size = content.length.toLong()

            TraceFileLoader.load(file = tempTrace(content = content), maxBytes = size).entries.size shouldBe 0
            messageOf(file = tempTrace(content = "$content "), maxBytes = size) shouldContain "maximum size of $size bytes"
        }

        test("a huge maxBytes does not overflow the read limit") {
            val file = tempTrace(content = """{"schema":"kuml.trace.v1","entries":[]}""")

            TraceFileLoader.load(file = file, maxBytes = Long.MAX_VALUE).entries.size shouldBe 0
        }

        test("rejects a payload nested 100000 levels deep without a StackOverflowError") {
            messageOf(file = tempTrace(content = nestedTrace(depth = 100_000))) shouldContain "nested deeper than 128"
        }

        test("accepts a depth of 128 and rejects 129") {
            TraceFileLoader.load(file = tempTrace(content = nestedTrace(depth = 128))).entries.size shouldBe 1
            messageOf(file = tempTrace(content = nestedTrace(depth = 129))) shouldContain "nested deeper than 128"
        }

        test("brackets and escaped quotes inside strings do not count as nesting") {
            val noise = "\\\"" + "[{".repeat(200) + "\\\\"
            val file = tempTrace(content = """{"schema":"kuml.trace.v1","modelId":"$noise","entries":[]}""")

            TraceFileLoader.load(file = file).entries.size shouldBe 0
        }

        // Named pipes exist on Linux and macOS only.
        val posix = File("/usr/bin/mkfifo").canExecute()

        test("reads a trace from a named pipe, which reports no length, and keeps the size limit").config(enabled = posix) {
            val content = """{"schema":"kuml.trace.v1","entries":[]}"""

            fun <T> throughPipe(block: (File) -> T): T {
                val dir = Files.createTempDirectory("kuml-trace-pipe").toFile()
                val pipe = dir.resolve("trace.json")
                try {
                    check(ProcessBuilder("/usr/bin/mkfifo", pipe.path).start().waitFor() == 0)
                    // The reader may stop early, the broken pipe of the writer is expected then.
                    val writer = thread(isDaemon = true) { runCatching { pipe.writeText(content) } }
                    return block(pipe).also { writer.join(10_000) }
                } finally {
                    dir.deleteRecursively()
                }
            }

            throughPipe { TraceFileLoader.load(file = it).entries.size } shouldBe 0
            throughPipe { messageOf(file = it, maxBytes = 5L) } shouldContain "maximum size of 5 bytes"
        }

        test("keeps the 5 MB limit for rendering although loadTrace accepts the file") {
            val file = tempTrace(content = """{"schema":"kuml.trace.v1","entries":[]}""" + " ".repeat(5_000_000))

            loadTrace(file = file).entries.size shouldBe 0
            messageOf(file = file) shouldContain "maximum size of 5000000 bytes"
        }

        // ── (5) Empty entries list loads to TraceFile with 0 entries ──

        test("empty entries list loads to TraceFile with 0 entries") {
            val empty =
                File.createTempFile("kuml-trace-empty", ".json").also {
                    it.writeText("""{"schema":"kuml.trace.v1","entries":[]}""")
                    it.deleteOnExit()
                }

            val result = TraceFileLoader.load(file = empty)

            result.schema shouldBe TraceFile.SCHEMA
            result.entries.size shouldBe 0
        }
    })
