package dev.kuml.cli

import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.testing.test
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.nio.file.Files
import kotlin.concurrent.thread

/** An unusable trace or events file ends the command with one message line and exit code 4. */
class RuntimeInputFileErrorTest :
    FunSpec({

        val dir = Files.createTempDirectory("kuml-input-file-error").toFile()
        afterSpec { dir.deleteRecursively() }

        fun file(
            name: String,
            content: String,
        ): File = dir.resolve(name).also { it.writeText(content) }

        val resources = "src/test/resources/simulate"
        val stmScript = File("$resources/order-lifecycle.kuml.kts").absolutePath
        val stmEvents = File("$resources/order-lifecycle.events.json").absolutePath
        val actScript = File("$resources/sysml2/simple-act.kuml.kts").absolutePath
        val actEvents = File("$resources/sysml2/simple-act.events.json").absolutePath
        val flowScript = File("$resources/uml/activity-decision.kuml.kts").absolutePath
        val flowEvents = File("$resources/uml/activity-decision.events.json").absolutePath

        /** Runs the CLI and returns the exit code, stdout and what went to stderr. */
        fun run(args: List<String>): Triple<Int, String, String> {
            val captured = ByteArrayOutputStream()
            val original = System.err
            System.setErr(PrintStream(captured, true, Charsets.UTF_8))
            try {
                val result = KumlCli().test(args)
                return Triple(result.statusCode, result.stdout, captured.toString(Charsets.UTF_8) + result.stderr)
            } finally {
                System.setErr(original)
            }
        }

        // `kuml trace replay --events` only reads the events for an activity trace.
        val actTrace by lazy {
            dir.resolve("act.trace.json").also {
                run(listOf("simulate", actScript, actEvents, "--out", it.absolutePath)).first shouldBe 0
            }
        }

        class InputPath(
            val name: String,
            val kind: String,
            val args: (String) -> List<String>,
        )

        val paths =
            listOf(
                InputPath("trace replay", "trace") { listOf("trace", "replay", it, stmScript) },
                InputPath("trace replay --events", "events") {
                    listOf("trace", "replay", actTrace.absolutePath, actScript, "--events", it)
                },
                InputPath("trace export", "trace") { listOf("trace", "export", it) },
                InputPath("simulate STM events", "events") { listOf("simulate", stmScript, it) },
                InputPath("simulate ACT events", "events") { listOf("simulate", actScript, it) },
                InputPath("simulate token-flow events", "events") { listOf("simulate", flowScript, it) },
                InputPath("simulate STM --expected", "trace") { listOf("simulate", stmScript, stmEvents, "--expected", it) },
                InputPath("simulate ACT --expected", "trace") { listOf("simulate", actScript, actEvents, "--expected", it) },
                InputPath("simulate token-flow --expected", "trace") {
                    listOf("simulate", flowScript, flowEvents, "--expected", it)
                },
                InputPath("run --adapter batch", "events") { listOf("run", "--adapter", "batch", "--events", it, stmScript) },
            )

        // One byte over the limit, written once and shared by all paths.
        val tooLarge by lazy {
            dir.resolve("too-large.json").also { big ->
                val block = ByteArray(1_000_000) { ' '.code.toByte() }
                big.outputStream().use { out ->
                    repeat(50) { out.write(block) }
                    out.write(' '.code)
                }
            }
        }

        val deep = "[".repeat(100_000) + "\"TOPSECRET\"" + "]".repeat(100_000)
        val broken = file(name = "broken.json", content = "TOPSECRETpassword=1")
        val empty = file(name = "empty.json", content = "")
        val wrongTraceSchema = file(name = "wrong-trace.json", content = """{"schema":"kuml.events.v1","entries":[]}""")
        val wrongEventsSchema = file(name = "wrong-events.json", content = """{"schema":"kuml.trace.v1","events":[]}""")
        val deepTrace =
            file(
                name = "deep-trace.json",
                content =
                    """{"entries":[{"type":"EventReceived","seqNo":0,"timestamp":"t","eventName":"e",""" +
                        """"payload":{"a":$deep}}]}""",
            )
        val deepEvents = file(name = "deep-events.json", content = """[{"name":"e","payload":{"a":$deep}}]""")

        fun assertLoadError(
            path: InputPath,
            input: File,
        ) {
            val (status, _, err) = run(path.args(input.absolutePath))

            withClue(err.take(2_000)) {
                status shouldBe ExitCodes.IO_ERROR
                val messages = err.lines().filter { "Failed to load" in it }
                messages.size shouldBe 1
                messages.single().startsWith("Failed to load ${path.kind}: ") shouldBe true
                messages.single() shouldContain input.name
                err shouldNotContain "Exception"
                err shouldNotContain "StackOverflow"
                err shouldNotContain "\tat "
                err shouldNotContain "TOPSECRET"
                err shouldNotContain "JSON input"
                err shouldNotContain input.absolutePath
            }
        }

        paths.forEach { path ->
            test("${path.name}: an unusable file gives one message and exit code 4") {
                val isTrace = path.kind == "trace"
                val inputs =
                    mapOf(
                        "broken" to broken,
                        "empty" to empty,
                        "wrong schema" to if (isTrace) wrongTraceSchema else wrongEventsSchema,
                        "deeply nested" to if (isTrace) deepTrace else deepEvents,
                        "too large" to tooLarge,
                    )

                inputs.forEach { (case, input) ->
                    withClue(case) { assertLoadError(path = path, input = input) }
                }
            }

            test("${path.name}: a missing file and a directory exit with code 4") {
                listOf(dir.resolve("missing.json"), dir).forEach { input ->
                    val error = shouldThrow<CliktError> { KumlCli().parse(path.args(input.absolutePath)) }

                    exitCodeFor(error) shouldBe ExitCodes.IO_ERROR
                }
            }
        }

        val unreadable = file(name = "unreadable.json", content = "{}").also { it.setReadable(false, false) }

        // chmod has no effect on Windows and for root.
        test("an unreadable file exits with code 4").config(enabled = !unreadable.canRead()) {
            paths.forEach { path ->
                withClue(path.name) {
                    val (status, _, err) = run(path.args(unreadable.absolutePath))

                    status shouldBe ExitCodes.IO_ERROR
                    err shouldContain "Failed to load ${path.kind}: "
                }
            }
        }

        // Named pipes exist on Linux and macOS only.
        val posix = File("/usr/bin/mkfifo").canExecute()

        test("trace export reads a trace from a named pipe").config(enabled = posix) {
            val pipe = dir.resolve("pipe.json")
            check(ProcessBuilder("/usr/bin/mkfifo", pipe.path).start().waitFor() == 0)
            val content = actTrace.readText()
            val writer = thread(isDaemon = true) { runCatching { pipe.writeText(content) } }

            val (status, _, err) =
                run(listOf("trace", "export", pipe.absolutePath, "-o", dir.resolve("pipe-export.json").absolutePath))
            writer.join(30_000)

            withClue(err) { status shouldBe 0 }
        }

        test("a trace that simulate writes above 5 MB is still read by --expected, replay and export") {
            val script =
                file(
                    name = "cycle.kuml.kts",
                    content =
                        """
                        stateDiagram(name = "Cycle") {
                            val init = initialState()
                            val a = state(name = "A") { entry = "enterA()" }
                            val b = state(name = "B") { entry = "enterB()" }
                            transition(source = init, target = a)
                            transition(source = a, target = b) { trigger = "tick()"; effect = "log()" }
                            transition(source = b, target = a) { trigger = "tick()"; effect = "log()" }
                        }
                        """.trimIndent(),
                ).absolutePath
            val events =
                file(
                    name = "ticks.json",
                    content = List(6_000) { """{"name":"tick"}""" }.joinToString(separator = ",", prefix = "[", postfix = "]"),
                ).absolutePath
            val trace = dir.resolve("cycle.trace.json")

            run(listOf("simulate", script, events, "--epoch-clock", "--out", trace.absolutePath)).first shouldBe 0
            trace.length() shouldBeGreaterThan 5_000_000L

            val commands =
                listOf(
                    listOf("simulate", script, events, "--epoch-clock", "--expected", trace.absolutePath),
                    listOf("trace", "replay", trace.absolutePath, script),
                    listOf("trace", "export", trace.absolutePath, "-o", dir.resolve("cycle.otlp.json").absolutePath),
                )
            commands.forEach { args ->
                val (status, _, err) = run(args)

                withClue("${args.take(2)}: ${err.take(2_000)}") { status shouldBe 0 }
            }
        }
    })
