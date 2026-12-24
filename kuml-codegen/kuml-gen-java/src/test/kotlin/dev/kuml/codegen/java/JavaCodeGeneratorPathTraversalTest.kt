package dev.kuml.codegen.java

import dev.kuml.codegen.api.UnsafeGeneratedNameException
import dev.kuml.core.model.KumlDiagram
import dev.kuml.uml.UmlClass
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.io.File
import java.nio.file.Files

class JavaCodeGeneratorPathTraversalTest :
    FunSpec({
        fun gen(
            name: String,
            options: Map<String, String> = emptyMap(),
        ): Pair<File, File> {
            val base = Files.createTempDirectory("kuml-java-traversal").toFile()
            val out = File(base, "out")
            JavaCodeGenerator().generate(
                diagram = KumlDiagram(name = "D", elements = listOf(UmlClass(id = "C", name = name))),
                outputDir = out,
                options = options,
            )
            return base to out
        }

        listOf("../../evil", "Foo/Bar", "..\\x", "/tmp/x").forEach { bad ->
            test("class name '$bad' is rejected and nothing is written outside") {
                val base = Files.createTempDirectory("kuml-java-traversal").toFile()
                val out = File(base, "out")
                shouldThrow<UnsafeGeneratedNameException> {
                    JavaCodeGenerator().generate(
                        diagram = KumlDiagram(name = "D", elements = listOf(UmlClass(id = "C", name = bad))),
                        outputDir = out,
                        options = emptyMap(),
                    )
                }
                base.walkTopDown().filter { it.isFile }.toList() shouldBe emptyList()
                base.deleteRecursively()
            }
        }

        listOf("a/../../x", "com..evil", "../x").forEach { pkg ->
            test("package option '$pkg' is rejected") {
                shouldThrow<UnsafeGeneratedNameException> { gen("Ok", mapOf("package" to pkg)) }
            }
        }

        test("legitimate unicode class name is accepted") {
            val (base, out) = gen("Größe")
            File(out, "Größe.java").exists() shouldBe true
            base.deleteRecursively()
        }
    })
