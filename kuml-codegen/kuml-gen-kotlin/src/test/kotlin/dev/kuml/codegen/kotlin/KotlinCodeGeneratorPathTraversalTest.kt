package dev.kuml.codegen.kotlin

import dev.kuml.codegen.api.UnsafeGeneratedNameException
import dev.kuml.core.model.KumlDiagram
import dev.kuml.uml.UmlClass
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.io.File
import java.nio.file.Files

class KotlinCodeGeneratorPathTraversalTest :
    FunSpec({
        listOf("../../evil", "Foo/Bar", "..\\x", "/tmp/x").forEach { bad ->
            test("class name '$bad' is rejected and nothing is written outside") {
                val base = Files.createTempDirectory("kuml-kt-traversal").toFile()
                val out = File(base, "out")
                shouldThrow<UnsafeGeneratedNameException> {
                    KotlinCodeGenerator().generate(
                        diagram = KumlDiagram(name = "D", elements = listOf(UmlClass(id = "C", name = bad))),
                        outputDir = out,
                        options = emptyMap(),
                    )
                }
                base.walkTopDown().filter { it.isFile }.toList() shouldBe emptyList()
                base.deleteRecursively()
            }
        }

        test("legitimate unicode class name is accepted") {
            val base = Files.createTempDirectory("kuml-kt-traversal").toFile()
            val out = File(base, "out")
            KotlinCodeGenerator().generate(
                diagram = KumlDiagram(name = "D", elements = listOf(UmlClass(id = "C", name = "Größe"))),
                outputDir = out,
                options = emptyMap(),
            )
            File(out, "Größe.kt").exists() shouldBe true
            base.deleteRecursively()
        }

        test("symlink in the output directory pointing outside is rejected") {
            val base = Files.createTempDirectory("kuml-kt-traversal").toFile()
            val out = File(base, "out").also { it.mkdirs() }
            val outside = File(base, "outside").also { it.mkdirs() }
            val link = File(out, "Evil.kt").toPath()
            val target = File(outside, "x.kt").also { it.writeText("x") }
            val created = runCatching { Files.createSymbolicLink(link, target.toPath()) }.isSuccess
            if (created) {
                shouldThrow<UnsafeGeneratedNameException> {
                    KotlinCodeGenerator().generate(
                        diagram = KumlDiagram(name = "D", elements = listOf(UmlClass(id = "C", name = "Evil"))),
                        outputDir = out,
                        options = emptyMap(),
                    )
                }
            }
            base.deleteRecursively()
        }
    })
