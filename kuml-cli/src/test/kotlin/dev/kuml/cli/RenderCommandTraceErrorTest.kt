package dev.kuml.cli

import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.testing.test
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.nio.file.Files

/** An unusable `--trace` file ends `kuml render` with a short message and exit code 4. */
class RenderCommandTraceErrorTest :
    FunSpec({

        val dir = Files.createTempDirectory("kuml-trace-error").toFile()
        afterSpec { dir.deleteRecursively() }

        fun file(
            name: String,
            content: String,
        ): File = dir.resolve(name).also { it.writeText(content) }

        val sequenceScript =
            file(
                name = "sequence.kuml.kts",
                content =
                    """
                    sequenceDiagram(name = "Submit") {
                        val frontend = lifeline(name = "Frontend")
                        val backend = lifeline(name = "Backend")
                        message(from = frontend, to = backend, label = "POST /orders")
                    }
                    """.trimIndent(),
            )

        val stateScript = File("src/test/resources/simulate/order-lifecycle.kuml.kts")
        val activityScript = File("src/test/resources/minimal-activity.kuml.kts")
        val bpmnScript = File("src/test/resources/latex/bpmn-process.kuml.kts")
        val sysml2StmScript = File("src/test/resources/latex/sysml2-stm.kuml.kts")
        val sysml2ActScript = File("src/test/resources/latex/sysml2-act.kuml.kts")

        /** [count] entries that every renderer counts towards its limit of 500. */
        fun tooManyEntries(entry: (Int) -> String): String =
            """{"schema":"kuml.trace.v1","entries":[${(0..500).joinToString(",", transform = entry)}]}"""

        val stateEntered = { i: Int -> """{"type":"StateEntered","seqNo":$i,"timestamp":"t","vertexId":"TOPSECRET"}""" }
        val tokenPlaced = { i: Int -> """{"type":"TokenPlaced","seqNo":$i,"timestamp":"t","nodeId":"TOPSECRET","clock":$i}""" }
        val messageSent = { i: Int ->
            """{"type":"MessageSent","seqNo":$i,"timestamp":"t","messageId":"TOPSECRET",""" +
                """"fromLifelineId":"a","toLifelineId":"b"}"""
        }

        val scripts =
            listOf(
                Triple("UML state", stateScript, stateEntered),
                Triple("UML activity", activityScript, tokenPlaced),
                Triple("UML sequence", sequenceScript, messageSent),
                Triple("BPMN process", bpmnScript, tokenPlaced),
                Triple("SysML 2 STM", sysml2StmScript, stateEntered),
                Triple("SysML 2 ACT", sysml2ActScript, tokenPlaced),
            )

        val badTraces =
            mapOf(
                "broken" to """{"schema":"kuml.trace.v1","entries":[TOPSECRET""",
                "empty" to "",
                "wrong schema" to """{"schema":"TOPSECRET","entries":[]}""",
                "over 5 MB" to "TOPSECRET".repeat(600_000),
                "deeply nested" to "[".repeat(5_000) + "\"TOPSECRET\"" + "]".repeat(5_000),
            )

        /** Runs `kuml render --animated --trace` and returns the exit code and what went to System.err. */
        fun render(
            script: File,
            trace: File,
            out: File,
            format: String,
        ): Pair<Int, String> {
            val captured = ByteArrayOutputStream()
            val original = System.err
            System.setErr(PrintStream(captured, true, Charsets.UTF_8))
            try {
                val result =
                    KumlCli().test(
                        listOf("render", script.path, "--animated", "--trace", trace.path, "-f", format, "-o", out.path),
                    )
                return result.statusCode to captured.toString(Charsets.UTF_8) + result.stderr
            } finally {
                System.setErr(original)
            }
        }

        fun assertTraceError(
            script: File,
            content: String,
            format: String = "svg",
        ) {
            val trace = file(name = "trace.json", content = content)
            val out = dir.resolve("out.$format").also { it.delete() }

            val (status, err) = render(script = script, trace = trace, out = out, format = format)

            withClue(err) {
                status shouldBe ExitCodes.IO_ERROR
                val message = err.lines().first { "Trace error:" in it }
                message shouldStartWith "Trace error:"
                message shouldContain trace.name
                err shouldNotContain "Exception"
                err shouldNotContain "\tat "
                err shouldNotContain "TOPSECRET"
                err shouldNotContain trace.absolutePath
                out.exists() shouldBe false
            }
        }

        scripts.forEach { (kind, script, entry) ->
            test("$kind: an unusable trace file gives a trace error and no output") {
                badTraces.forEach { (case, content) ->
                    withClue(case) { assertTraceError(script = script, content = content) }
                }
            }

            test("$kind: a trace over 500 entries gives a trace error and no output") {
                assertTraceError(script = script, content = tooManyEntries(entry))
            }
        }

        test("the trace error of an animated export comes before the encoder") {
            assertTraceError(script = stateScript, content = "TOPSECRET", format = "apng")
            assertTraceError(script = stateScript, content = tooManyEntries(stateEntered), format = "apng")
        }

        test("a missing trace file and a directory exit with code 4") {
            listOf(dir.resolve("missing.json"), dir).forEach { trace ->
                val error =
                    shouldThrow<CliktError> {
                        KumlCli().parse(listOf("render", stateScript.path, "--animated", "--trace", trace.path))
                    }

                exitCodeFor(error) shouldBe ExitCodes.IO_ERROR
            }
        }

        val unreadable = file(name = "unreadable.json", content = "{}").also { it.setReadable(false, false) }

        // chmod has no effect on Windows and for root.
        test("an unreadable trace file exits with code 4").config(enabled = !unreadable.canRead()) {
            val out = dir.resolve("unreadable.svg")

            val (status, err) = render(script = stateScript, trace = unreadable, out = out, format = "svg")

            withClue(err) {
                status shouldBe ExitCodes.IO_ERROR
                err shouldContain "I/O error:"
                out.exists() shouldBe false
            }
        }

        test("the help of dump-json names all supported types") {
            val help = KumlCli().test(listOf("dump-json", "--help")).stdout.replace(Regex("\\s+"), " ")

            listOf("UML", "C4", "SysML 2", "ERM", "BPMN", "Service Blueprint", "UI wireframe").forEach {
                help shouldContain it
            }
        }

        test("the help of render names Service Blueprint") {
            KumlCli().test(listOf("render", "--help")).stdout.replace(Regex("\\s+"), " ") shouldContain "Service Blueprint"
        }
    })
