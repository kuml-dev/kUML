package dev.kuml.cli.plugin

import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.nio.file.Files

/**
 * The Kotlin source written by `kuml plugin init` must compile against the current plugin API, and its
 * imports must be in the order ktlint expects (the generated build runs `ktlintCheck`). Scaffolds of the
 * experimental SPIs must compile without an opt-in warning (ADR-0018).
 */
class PluginInitScaffoldCompileTest :
    FunSpec({

        listOf("theme", "renderer", "layout", "codegen", "reverse").forEach { category ->
            test("generated $category plugin source compiles and has sorted imports") {
                val tmpDir = Files.createTempDirectory("kuml-init-compile-$category").toFile()
                try {
                    val spec =
                        PluginInitSpec.from(
                            category = category,
                            pluginId = "com.example.my-$category",
                            pluginName = "My Plugin",
                            maintainer = "Test Author",
                            homepage = "https://example.com",
                            licenseSpdx = "Apache-2.0",
                        )
                    PluginScaffolder.scaffold(category = category, spec = spec, targetDir = tmpDir, force = true, echo = {})
                    val source = File(tmpDir, "src/main/kotlin/${spec.packageDir}/${spec.className}.kt")

                    val imports = source.readLines().filter { it.startsWith("import ") }.map { it.removePrefix("import ") }
                    val standardLibrary = Regex("^(java|javax|kotlin)\\..*")
                    imports shouldBe imports.sortedWith(compareBy<String> { standardLibrary.matches(it) }.thenBy { it })

                    val (exitCode, output) = compile(source = source, outDir = File(tmpDir, "classes"))
                    withClue(output) { exitCode shouldBe ExitCode.OK }
                    output shouldNotContain EXPERIMENTAL_MESSAGE
                    output shouldNotContain "requires opt-in"

                    if (category in EXPERIMENTAL_CATEGORIES) {
                        // Negative control: without the opt-in the same source still compiles, but warns.
                        val optIn = "@OptIn(ExperimentalKumlPluginApi::class)"
                        val original = source.readText()
                        original shouldContain optIn
                        source.writeText(original.replace("$optIn\n", ""))
                        val (controlExit, controlOutput) = compile(source = source, outDir = File(tmpDir, "classes-control"))
                        withClue(controlOutput) { controlExit shouldBe ExitCode.OK }
                        controlOutput shouldContain EXPERIMENTAL_MESSAGE
                    } else {
                        source.readText() shouldNotContain "ExperimentalKumlPluginApi"
                    }
                } finally {
                    tmpDir.deleteRecursively()
                }
            }
        }
    })

private const val EXPERIMENTAL_MESSAGE = "experimental kUML plugin API"

private val EXPERIMENTAL_CATEGORIES = setOf("codegen", "reverse", "renderer")

private fun compile(
    source: File,
    outDir: File,
): Pair<ExitCode, String> {
    val output = ByteArrayOutputStream()
    val exitCode =
        K2JVMCompiler().exec(
            PrintStream(output),
            "-d",
            outDir.absolutePath,
            "-classpath",
            System.getProperty("java.class.path"),
            "-no-stdlib",
            "-no-reflect",
            "-jvm-target",
            "21",
            "-Xexplicit-api=strict",
            source.absolutePath,
        )
    return exitCode to output.toString()
}
