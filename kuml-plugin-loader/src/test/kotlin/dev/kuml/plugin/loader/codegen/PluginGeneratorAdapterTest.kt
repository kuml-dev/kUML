@file:OptIn(ExperimentalKumlPluginApi::class)

package dev.kuml.plugin.loader.codegen

import dev.kuml.codegen.api.CodeGenerationException
import dev.kuml.core.model.KumlDiagram
import dev.kuml.plugin.api.codegen.GeneratedFile
import dev.kuml.plugin.api.codegen.KumlPluginGenerator
import dev.kuml.plugin.api.core.ExperimentalKumlPluginApi
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files

private class HostileException : RuntimeException() {
    override val message: String get() = throw IllegalStateException("getMessage must not be called")

    override fun toString(): String = throw IllegalStateException("toString must not be called")
}

class PluginGeneratorAdapterTest :
    FunSpec({
        lateinit var out: File

        beforeEach { out = Files.createTempDirectory("kuml-adapter-test").toFile() }
        afterEach { out.deleteRecursively() }

        fun generator(body: (KumlDiagram, Map<String, String>) -> List<GeneratedFile>) =
            object : KumlPluginGenerator {
                override val id = "fake"
                override val displayName = "Fake"

                override fun generate(
                    diagram: KumlDiagram,
                    options: Map<String, String>,
                ): List<GeneratedFile> = body(diagram, options)
            }

        fun PluginGeneratorAdapter.run(options: Map<String, String> = emptyMap()) =
            generate(diagram = KumlDiagram(name = "D"), outputDir = out, options = options)

        fun failureOf(body: () -> List<GeneratedFile>): CodeGenerationException =
            shouldThrow { PluginGeneratorAdapter(delegate = generator { _, _ -> body() }).run() }

        test("id and displayName are read once; diagram and options arrive") {
            var reads = 0
            val delegate =
                object : KumlPluginGenerator {
                    override val id: String
                        get() = "counted".also { reads++ }
                    override val displayName: String
                        get() = "Counted".also { reads++ }

                    override fun generate(
                        diagram: KumlDiagram,
                        options: Map<String, String>,
                    ): List<GeneratedFile> = listOf(GeneratedFile(path = diagram.name, content = options.getValue("k")))
                }
            val adapter = PluginGeneratorAdapter(delegate = delegate)

            repeat(2) { adapter.id shouldBe "counted" }
            adapter.displayName shouldBe "Counted"
            adapter.run(options = mapOf("k" to "v")).single().readText() shouldBe "v"
            reads shouldBe 2
        }

        test("an endless list stops at the limit") {
            val endless =
                object : AbstractList<GeneratedFile>() {
                    override val size: Int = Int.MAX_VALUE

                    override fun get(index: Int) = GeneratedFile(path = "f$index", content = "")
                }
            val adapter =
                PluginGeneratorAdapter(
                    delegate = generator { _, _ -> endless },
                    writer = GeneratedFileWriter(GeneratedFileWriter.Limits(maxFiles = 3)),
                )

            shouldThrow<CodeGenerationException> { adapter.run() }.message!! shouldContain "more than 3 files"
            out.list()!!.size shouldBe 0
        }

        test("null and foreign elements are rejected") {
            listOf<Any?>(null, "text").forEach { element ->
                @Suppress("UNCHECKED_CAST")
                val failure = failureOf { listOf(element) as List<GeneratedFile> }

                failure.message!! shouldContain "not a GeneratedFile"
            }
        }

        test("a throwing generate and a throwing iterator become CodeGenerationException") {
            failureOf { throw IllegalStateException("\u001b[2Jsecret") }.message!! shouldNotContain "secret"

            val broken =
                object : AbstractList<GeneratedFile>() {
                    override val size: Int = 1

                    override fun get(index: Int): GeneratedFile = throw AssertionError("boom")
                }
            failureOf { broken }.message!! shouldContain "Generator 'fake' failed (java.lang.AssertionError)"
        }

        test("a hostile exception is reported without calling its methods") {
            failureOf { throw HostileException() }.message!! shouldContain "HostileException"
        }

        test("a business failure keeps its sanitised message") {
            val failure = failureOf { throw CodeGenerationException(message = "no\u001bclasses") }

            failure.message shouldBe "no?classes"
            failure.cause.shouldBeNull()
        }

        test("OutOfMemoryError propagates") {
            shouldThrow<OutOfMemoryError> {
                PluginGeneratorAdapter(delegate = generator { _, _ -> throw OutOfMemoryError("fixture") }).run()
            }
        }
    })
