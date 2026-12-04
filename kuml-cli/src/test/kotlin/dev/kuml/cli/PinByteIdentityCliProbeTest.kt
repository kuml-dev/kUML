@file:Suppress("RequireNamedArguments")

package dev.kuml.cli

import io.kotest.core.spec.style.FunSpec
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

/**
 * Byte identity probe for the note `pin` wave: renders every vault example, every `*.kuml.kts` fixture and (locally only) every
 * PAL document through [RenderPipeline] (SVG and LaTeX, default theme and padding) and writes `name sha256` to
 * `build/sample-output/pin-cli-hashes.txt`. Uses only APIs that existed before `pin`, so it runs unchanged on `master`;
 * `diff` of both files must be empty. A render that fails is recorded as `error:<exception class>`.
 */
class PinByteIdentityCliProbeTest :
    FunSpec({
        timeout = 3_600_000L

        val fenced = Regex("```kuml\\s*\\n(.*?)\\n```", RegexOption.DOT_MATCHES_ALL)
        val palDir = File("/Users/irakli/Documents/kUML/Workspaces/personalschleuse-pal-bereich-mixing-asp-81/models")

        fun sha(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

        test("renders of all example scripts are hashed (compared by hand against master)") {
            val scripts = sortedMapOf<String, String>()
            val resources = File("../kuml-tests/kuml-vault-examples-tests/src/test/resources")
            resources.walkTopDown().filter { it.isFile && (it.extension == "md" || it.name.endsWith(".kuml.kts")) }.forEach { f ->
                val text = f.readText()
                val script = if (f.extension == "md") fenced.find(text)?.groupValues?.get(1) else text
                if (script != null) scripts["examples/${f.relativeTo(resources).path}"] = script
            }
            if (palDir.isDirectory && System.getenv("CI") == null) {
                palDir.listFiles { f -> f.extension == "md" }.orEmpty().forEach { f ->
                    fenced
                        .find(f.readText())
                        ?.groupValues
                        ?.get(1)
                        ?.let { scripts["pal/${f.nameWithoutExtension}"] = it }
                }
            }
            val dir = Files.createTempDirectory("kuml-pin-probe").toFile()
            val lines = mutableListOf<String>()
            try {
                var i = 0
                for ((name, script) in scripts) {
                    val input = File(dir, "s${i++}.kuml.kts").apply { writeText(script) }
                    for (format in listOf("svg", "latex")) {
                        val out = File(dir, "out-$i.$format")
                        val hash =
                            runCatching {
                                RenderPipeline.run(input = input, output = out.toPath(), format = format, width = 1200, themeName = null)
                                // the source file name is part of some outputs only through the temp name; it is stable per index
                                sha(out.readBytes())
                            }.getOrElse { "error:${it::class.simpleName}" }
                        lines += "$format $name $hash"
                    }
                }
            } finally {
                dir.deleteRecursively()
            }
            File("build/sample-output").mkdirs()
            File("build/sample-output/pin-cli-hashes.txt").writeText(lines.sorted().joinToString("\n") + "\n")
            println("[pin-probe] ${lines.size} hashes written")
            check(lines.isNotEmpty())
        }
    })
