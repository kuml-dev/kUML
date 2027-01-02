package dev.kuml.runtime

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.concurrent.thread

/** Size, depth and error-message limits of [loadTrace] and [loadEvents]. */
class TraceIoLimitsTest :
    FunSpec({

        val dir = Files.createTempDirectory("kuml-trace-io-limits").toFile()
        afterSpec { dir.deleteRecursively() }

        var counter = 0

        fun file(bytes: ByteArray): File = dir.resolve("input-${counter++}.json").also { it.writeBytes(bytes) }

        fun file(content: String): File = file(bytes = content.toByteArray())

        /** One of the accepted file forms; [nested] gives a document that is exactly `depth` levels deep. */
        class Form(
            val name: String,
            val label: String,
            val schema: String,
            val valid: String,
            val withoutSchema: String,
            val load: (File, Long?) -> Int,
            val nested: (Int) -> String,
            val otherSchema: (String) -> String,
        )

        fun arrays(count: Int): String = "[".repeat(count) + "]".repeat(count)

        fun events(
            file: File,
            maxBytes: Long?,
        ): Int = (if (maxBytes == null) loadEvents(file = file) else loadEvents(file = file, maxBytes = maxBytes)).size

        val traceForm =
            Form(
                name = "trace",
                label = "Trace",
                schema = TraceFile.SCHEMA,
                valid =
                    """{"schema":"kuml.trace.v1","entries":""" +
                        """[{"type":"StateEntered","seqNo":0,"timestamp":"t","vertexId":"a"}]}""",
                withoutSchema = """{"entries":[{"type":"StateEntered","seqNo":0,"timestamp":"t","vertexId":"a"}]}""",
                load = { file, maxBytes ->
                    (if (maxBytes == null) loadTrace(file = file) else loadTrace(file = file, maxBytes = maxBytes)).entries.size
                },
                nested = { depth ->
                    """{"entries":[{"type":"EventReceived","seqNo":0,"timestamp":"t","eventName":"e",""" +
                        """"payload":{"a":""" + arrays(depth - 4) + "}}]}"
                },
                otherSchema = { schema -> """{"schema":"$schema","entries":[]}""" },
            )
        val arrayForm =
            Form(
                name = "events array",
                label = "Events",
                schema = EventFile.SCHEMA,
                valid = "  \n" + """[{"name":"confirm"}]""",
                withoutSchema = """[{"name":"confirm"}]""",
                load = ::events,
                nested = { depth -> """[{"name":"e","payload":{"a":""" + arrays(depth - 3) + "}}]" },
                // A bare array has no schema field, so the wrapper is used.
                otherSchema = { schema -> """{"schema":"$schema","events":[]}""" },
            )
        val wrapperForm =
            Form(
                name = "events wrapper",
                label = "Events",
                schema = EventFile.SCHEMA,
                valid = """{"schema":"kuml.events.v1","events":[{"name":"confirm"}]}""",
                withoutSchema = """{"events":[{"name":"confirm"}]}""",
                load = ::events,
                nested = { depth -> """{"events":[{"name":"e","payload":{"a":""" + arrays(depth - 4) + "}}]}" },
                otherSchema = { schema -> """{"schema":"$schema","events":[]}""" },
            )

        fun rejected(
            form: Form,
            file: File,
            maxBytes: Long? = null,
        ): String {
            val error = shouldThrow<IllegalArgumentException> { form.load(file, maxBytes) }
            error.cause.shouldBeNull()
            val message = error.message.orEmpty()
            message shouldContain "file '${file.name}'"
            message shouldNotContain "TOPSECRET"
            message shouldNotContain "JSON input"
            message shouldNotContain file.absolutePath
            return message
        }

        // Named pipes exist on Linux and macOS only.
        val posix = File("/usr/bin/mkfifo").canExecute()

        fun <T> throughPipe(
            content: String,
            block: (File) -> T,
        ): T {
            val pipeDir = Files.createTempDirectory(dir.toPath(), "pipe").toFile()
            val pipe = pipeDir.resolve("input.json")
            check(ProcessBuilder("/usr/bin/mkfifo", pipe.path).start().waitFor() == 0)
            // The reader may stop early, the broken pipe of the writer is expected then.
            val writer = thread(isDaemon = true) { runCatching { pipe.writeText(content) } }
            return block(pipe).also { writer.join(30_000) }
        }

        listOf(traceForm, arrayForm, wrapperForm).forEach { form ->
            test("${form.name}: a valid file loads, also without a schema field") {
                form.load(file(content = form.valid), null) shouldBe 1
                form.load(file(content = form.withoutSchema), null) shouldBe 1
            }

            test("${form.name}: a broken, empty or binary file is rejected without its content") {
                val inputs =
                    listOf(
                        "TOPSECRETpassword=1".toByteArray(),
                        (form.valid.dropLast(1) + "TOPSECRET").toByteArray(),
                        ByteArray(0),
                        ByteArray(256) { it.toByte() },
                    )

                inputs.forEach { bytes ->
                    rejected(form = form, file = file(bytes = bytes)) shouldContain "not a valid ${form.schema}"
                }
            }

            test("${form.name}: only a well-formed schema id is repeated") {
                val unknown = rejected(form = form, file = file(content = form.otherSchema("TOPSECRET")))
                unknown shouldContain "unsupported schema"
                unknown shouldContain form.schema

                val known = rejected(form = form, file = file(content = form.otherSchema("kuml.other.v2")))
                known shouldContain "schema 'kuml.other.v2'"
                known shouldContain form.schema
            }

            test("${form.name}: loads exactly maxBytes and rejects one byte more") {
                val size =
                    form.valid
                        .toByteArray()
                        .size
                        .toLong()

                form.load(file(content = form.valid), size) shouldBe 1
                rejected(form = form, file = file(content = form.valid + " "), maxBytes = size) shouldContain
                    "${form.label} file"
                rejected(form = form, file = file(content = form.valid + " "), maxBytes = size) shouldContain
                    "exceeds the maximum size of $size bytes"
            }

            test("${form.name}: a file of 50000001 bytes is over the default limit") {
                val big = dir.resolve("big-${counter++}.json")
                val block = ByteArray(1_000_000) { ' '.code.toByte() }
                big.outputStream().use { out ->
                    repeat(50) { out.write(block) }
                    out.write(' '.code)
                }
                try {
                    big.length() shouldBe 50_000_001L
                    rejected(form = form, file = big) shouldContain "exceeds the maximum size of 50000000 bytes"
                } finally {
                    big.delete()
                }
            }

            test("${form.name}: accepts a depth of 128 and rejects 129 and 100000") {
                form.load(file(content = form.nested(128)), null) shouldBe 1
                listOf(129, 100_000).forEach { depth ->
                    withClue(depth) {
                        rejected(form = form, file = file(content = form.nested(depth))) shouldContain "nested deeper than 128"
                    }
                }
            }

            test("${form.name}: a missing file and a directory are I/O errors") {
                shouldThrow<IOException> { form.load(dir.resolve("missing.json"), null) }
                shouldThrow<IOException> { form.load(dir, null) }
            }

            test("${form.name}: reads a named pipe, which reports no length, and keeps the size limit").config(enabled = posix) {
                throughPipe(content = form.valid) { form.load(it, null) } shouldBe 1
                throughPipe(content = form.valid) { rejected(form = form, file = it, maxBytes = 5L) } shouldContain
                    "maximum size of 5 bytes"
            }
        }

        test("brackets inside strings do not count as nesting") {
            val noise = "[{".repeat(200)

            loadTrace(file = file(content = """{"modelId":"$noise","entries":[]}""")).modelId shouldBe noise
            loadEvents(file = file(content = """[{"name":"$noise"}]""")).single().name shouldBe noise
        }

        test("a large legitimate trace of 100000 entries still loads") {
            val entries =
                List(100_000) { i ->
                    TraceEntry.StateEntered(seqNo = i.toLong(), timestamp = "1970-01-01T00:00:00Z", vertexId = "state-$i")
                }
            val large = dir.resolve("large.json")
            try {
                writeTrace(trace = entries, file = large, modelId = "Large")

                large.length() shouldBeGreaterThan 5_000_000L
                loadTrace(file = large).entries shouldBe entries
            } finally {
                large.delete()
            }
        }
    })
