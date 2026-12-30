@file:OptIn(ExperimentalKumlPluginApi::class)

package dev.kuml.plugin.loader.reverse

import dev.kuml.codegen.reverse.ReverseDiagnostic
import dev.kuml.codegen.reverse.ReverseRequest
import dev.kuml.codegen.reverse.ReverseResult
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.plugin.api.core.ExperimentalKumlPluginApi
import dev.kuml.plugin.api.reverse.KumlPluginReverseEngine
import dev.kuml.plugin.api.reverse.ReverseInput
import dev.kuml.plugin.api.reverse.ReverseOutput
import dev.kuml.plugin.loader.loader.IncompatibleContributionException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private val MODEL =
    KumlModel(root = KumlDiagram(name = "m"), language = ModelingLanguage.UML, level = ModelLevel.PIM, name = "m")

private class Engine(
    private val includes: List<String> = listOf("*.txt"),
    private val excludes: List<String> = emptyList(),
    private val body: (ReverseInput) -> ReverseOutput = { ReverseOutput(model = MODEL) },
) : KumlPluginReverseEngine {
    var reads = 0
    val inputs = mutableListOf<ReverseInput>()
    override val id: String
        get() = "fake".also { reads++ }
    override val description: String
        get() = "Fake".also { reads++ }
    override val includeGlobs: List<String>
        get() = includes.also { reads++ }
    override val excludeGlobs: List<String>
        get() = excludes.also { reads++ }

    override fun analyze(input: ReverseInput): ReverseOutput {
        inputs += input
        return body(input)
    }
}

private fun diagnostic(
    severity: ReverseDiagnostic.Severity,
    message: String = "m",
) = ReverseDiagnostic(severity = severity, code = "REV-X-001", message = message)

/** A list that runs plugin code while it is read. */
private class ScriptedList<T>(
    private val source: () -> Iterator<T>,
) : AbstractList<T>() {
    override val size: Int get() = 1

    override fun get(index: Int): T = error("not used")

    override fun iterator(): Iterator<T> = source()
}

private class HostileException : RuntimeException() {
    override val message: String get() = throw IllegalStateException("getMessage must not be called")

    override fun toString(): String = throw IllegalStateException("toString must not be called")
}

class PluginReverseEngineAdapterTest :
    FunSpec({
        lateinit var root: File

        beforeEach {
            root = Files.createTempDirectory("kuml-adapter-test").toFile()
            File(root, "a.txt").writeText("A")
            File(root, "b.txt").writeText("B")
            File(root, "c.md").writeText("C")
        }
        afterEach { root.deleteRecursively() }

        fun request(
            include: List<String> = ReverseRequest.DEFAULT_INCLUDE_GLOBS,
            exclude: List<String> = emptyList(),
        ) = ReverseRequest(sourceRoots = listOf(root.toPath()), includeGlobs = include, excludeGlobs = exclude)

        fun run(
            engine: KumlPluginReverseEngine,
            request: ReverseRequest = request(),
        ): ReverseResult = runBlocking { PluginReverseEngineAdapter(delegate = engine).analyze(request) }

        fun failureOf(engine: KumlPluginReverseEngine) = run(engine).shouldBeInstanceOf<ReverseResult.Failure>()

        fun Engine.files() = inputs.single().files.map { it.path }

        test("id, description and globs are read once") {
            val engine = Engine()
            val adapter = PluginReverseEngineAdapter(delegate = engine)
            repeat(2) {
                adapter.id shouldBe "fake"
                adapter.description shouldBe "Fake"
                runBlocking { adapter.analyze(request()) }
            }
            engine.reads shouldBe 4
        }

        test("an engine without include globs or with an invalid glob is rejected") {
            shouldThrow<IncompatibleContributionException> { PluginReverseEngineAdapter(delegate = Engine(includes = emptyList())) }
            shouldThrow<IncompatibleContributionException> { PluginReverseEngineAdapter(delegate = Engine(includes = listOf("{"))) }
            shouldThrow<IncompatibleContributionException> {
                PluginReverseEngineAdapter(delegate = Engine(includes = List(101) { "*.txt" }))
            }
        }

        test("the Java default and empty includes mean that no include is given") {
            listOf(ReverseRequest.DEFAULT_INCLUDE_GLOBS, emptyList()).forEach { include ->
                val engine = Engine()
                val success = run(engine, request(include = include)).shouldBeInstanceOf<ReverseResult.Success>()
                engine.files() shouldBe listOf("a.txt", "b.txt")
                success.filesAnalysed shouldBe 2
                success.model shouldBe MODEL
            }
        }

        test("a request include narrows, excludes of both sides win") {
            val narrowed = Engine()
            run(narrowed, request(include = listOf("a.*", "*.md")))
            narrowed.files() shouldBe listOf("a.txt")

            val excluded = Engine(excludes = listOf("a.*"))
            run(excluded, request(include = listOf("a.txt", "b.txt")))
            excluded.files() shouldBe listOf("b.txt")

            val requestExclude = Engine()
            run(requestExclude, request(exclude = listOf("b.*")))
            requestExclude.files() shouldBe listOf("a.txt")
        }

        test("an invalid request glob is REV-CORE-003") {
            val engine = Engine()
            val failure = run(engine, request(exclude = listOf("{"))).shouldBeInstanceOf<ReverseResult.Failure>()
            failure.errors.single().code shouldBe "REV-CORE-003"
            engine.inputs.shouldBeEmpty()
        }

        test("without files the plugin is not called") {
            val engine = Engine(includes = listOf("*.none"))
            failureOf(engine).errors.single().code shouldBe "REV-CORE-001"
            engine.inputs.shouldBeEmpty()
        }

        test("the file list handed to the plugin is read-only") {
            val engine =
                Engine(body = { input ->
                    @Suppress("UNCHECKED_CAST")
                    (input.files as MutableList<Any>).clear()
                    ReverseOutput(model = MODEL)
                })
            failureOf(engine).errors.single().code shouldBe "REV-PLUG-007"
        }

        test("no model is a failure, with an added error only if the plugin reported none") {
            val silent = failureOf(Engine(body = { ReverseOutput(model = null) }))
            silent.errors.map { it.code } shouldBe listOf("REV-PLUG-007")

            val reported =
                failureOf(
                    Engine(body = {
                        ReverseOutput(model = null, diagnostics = listOf(diagnostic(severity = ReverseDiagnostic.Severity.ERROR)))
                    }),
                )
            reported.errors.map { it.code } shouldBe listOf("REV-X-001")
        }

        test("an error diagnostic next to a model stays a success") {
            val result =
                run(
                    Engine(body = {
                        ReverseOutput(model = MODEL, diagnostics = listOf(diagnostic(severity = ReverseDiagnostic.Severity.ERROR)))
                    }),
                )
            result.shouldBeInstanceOf<ReverseResult.Success>().diagnostics shouldHaveSize 1
        }

        test("a throwing engine is a failure without the text of the exception") {
            val failure = failureOf(Engine(body = { throw IllegalStateException("\u001b[2Jsecret-text") }))
            val message = failure.errors.single().message
            message shouldContain "java.lang.IllegalStateException"
            message shouldNotContain "secret-text"

            failureOf(Engine(body = { throw HostileException() })).errors.single().code shouldBe "REV-PLUG-007"
            failureOf(Engine(body = { throw NoClassDefFoundError("x/Y") })).errors.single().code shouldBe "REV-PLUG-007"
        }

        test("a throwing iterator, a foreign element and a null element are failures") {
            val lists: List<List<Any?>> =
                listOf(
                    ScriptedList { throw IllegalStateException("iterator") },
                    listOf("not a diagnostic"),
                    listOf(null),
                )
            lists.forEach { list ->
                @Suppress("UNCHECKED_CAST")
                val engine = Engine(body = { ReverseOutput(model = MODEL, diagnostics = list as List<ReverseDiagnostic>) })
                failureOf(engine).errors.single().code shouldBe "REV-PLUG-007"
            }
        }

        test("an endless diagnostic list is cut") {
            val endless = ScriptedList { generateSequence { diagnostic(severity = ReverseDiagnostic.Severity.INFO) }.iterator() }
            val success =
                run(Engine(body = { ReverseOutput(model = MODEL, diagnostics = endless) }))
                    .shouldBeInstanceOf<ReverseResult.Success>()
            success.diagnostics shouldHaveSize 10_001
            success.diagnostics.last().code shouldBe "REV-PLUG-008"
        }

        test("a stack overflow is a failure, also when wrapped") {
            listOf(StackOverflowError(), ExceptionInInitializerError(StackOverflowError())).forEach { error ->
                failureOf(Engine(body = { throw error })).errors.single().code shouldBe "REV-PLUG-007"
            }
        }

        test("an OutOfMemoryError propagates") {
            shouldThrow<OutOfMemoryError> { run(Engine(body = { throw OutOfMemoryError("fixture") })) }
        }

        test("the texts of plugin diagnostics are sanitised and bounded") {
            val hostile =
                ReverseDiagnostic(
                    severity = ReverseDiagnostic.Severity.WARN,
                    code = "c".repeat(100),
                    message = "a\u001b\nb" + "m".repeat(2000),
                    file = "f\u202E" + "f".repeat(2000),
                    line = 7,
                )
            val copy =
                run(Engine(body = { ReverseOutput(model = MODEL, diagnostics = listOf(hostile)) }))
                    .shouldBeInstanceOf<ReverseResult.Success>()
                    .diagnostics
                    .single()
            copy.code.length shouldBe 40
            copy.message.length shouldBe 1000
            copy.message shouldContain "a??b"
            copy.file!!.length shouldBe 1024
            copy.file!! shouldContain "f?"
            copy.line shouldBe 7
        }

        test("classpath JARs are reported as ignored") {
            val withJars = request().copy(classpathJars = listOf(root.toPath().resolve("x.jar")))
            val success = run(Engine(), withJars).shouldBeInstanceOf<ReverseResult.Success>()
            success.diagnostics.map { it.code } shouldBe listOf("REV-PLUG-010")
        }

        val short = Duration.ofMillis(200)

        fun runLimited(engine: KumlPluginReverseEngine): ReverseResult =
            runBlocking { PluginReverseEngineAdapter(delegate = engine, timeout = short).analyze(request()) }

        test("an engine that sleeps too long is REV-PLUG-011, its daemon thread is interrupted") {
            val interrupted = CountDownLatch(1)
            var worker: Thread? = null
            val engine =
                Engine(body = {
                    worker = Thread.currentThread()
                    try {
                        Thread.sleep(60_000)
                    } catch (e: InterruptedException) {
                        interrupted.countDown()
                        throw e
                    }
                    ReverseOutput(model = MODEL)
                })
            val error = runLimited(engine).shouldBeInstanceOf<ReverseResult.Failure>().errors.single()
            error.code shouldBe "REV-PLUG-011"
            error.message shouldContain "did not finish"
            interrupted.await(10, TimeUnit.SECONDS) shouldBe true
            worker.shouldNotBeNull().isDaemon shouldBe true
        }

        test("an engine that ignores the interrupt does not keep the caller waiting") {
            val release = CountDownLatch(1)
            val engine =
                Engine(body = {
                    var released = false
                    while (!released) {
                        try {
                            released = release.await(60, TimeUnit.SECONDS)
                        } catch (_: InterruptedException) {
                            // ignored on purpose
                        }
                    }
                    ReverseOutput(model = MODEL)
                })
            try {
                runLimited(engine)
                    .shouldBeInstanceOf<ReverseResult.Failure>()
                    .errors
                    .single()
                    .code shouldBe "REV-PLUG-011"
            } finally {
                release.countDown()
            }
        }

        test("a diagnostic list that hangs is covered by the limit") {
            val release = CountDownLatch(1)
            val hanging =
                ScriptedList<ReverseDiagnostic> {
                    release.await()
                    emptyList<ReverseDiagnostic>().iterator()
                }
            try {
                val engine = Engine(body = { ReverseOutput(model = MODEL, diagnostics = hanging) })
                runLimited(engine)
                    .shouldBeInstanceOf<ReverseResult.Failure>()
                    .errors
                    .single()
                    .code shouldBe "REV-PLUG-011"
            } finally {
                release.countDown()
            }
        }

        test("an InterruptedException of the plugin is a plugin failure") {
            val failure = failureOf(Engine(body = { throw InterruptedException("fixture") }))
            failure.errors.single().code shouldBe "REV-PLUG-007"
        }

        test("cancelling the coroutine cancels the run and interrupts the plugin") {
            val started = CountDownLatch(1)
            val interrupted = CountDownLatch(1)
            val engine =
                Engine(body = {
                    started.countDown()
                    try {
                        Thread.sleep(60_000)
                    } catch (e: InterruptedException) {
                        interrupted.countDown()
                        throw e
                    }
                    ReverseOutput(model = MODEL)
                })
            val adapter = PluginReverseEngineAdapter(delegate = engine)
            runBlocking {
                val run = async(Dispatchers.Default) { adapter.analyze(request()) }
                started.await(30, TimeUnit.SECONDS) shouldBe true
                run.cancel()
                shouldThrow<CancellationException> { run.await() }
            }
            interrupted.await(30, TimeUnit.SECONDS) shouldBe true
        }

        test("the engine with another limit reads nothing from the plugin again") {
            val engine = Engine()
            val limited = PluginReverseEngineAdapter(delegate = engine).limitedTo(Duration.ofSeconds(60))
            limited.id shouldBe "fake"
            limited.description shouldBe "Fake"
            runBlocking { limited.analyze(request()) }.shouldBeInstanceOf<ReverseResult.Success>()
            engine.reads shouldBe 4
        }
    })
