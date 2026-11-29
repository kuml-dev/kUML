@file:Suppress("RequireNamedArguments")

package dev.kuml.vaultexamples

import io.kotest.core.spec.style.FunSpec
import java.io.File
import java.security.MessageDigest

/**
 * PAL Welle Y14 byte identity probe: renders every vault example, every `*.kuml.kts` classpath fixture and (locally only, never
 * on CI) every PAL document and writes `name sha256` per rendered SVG to `build/sample-output/y14-hashes.txt`. The same test
 * runs on `master` and on the branch; `diff` of the two files shows which diagram changed. No fixed golden is committed: the
 * hashes depend on the fonts of the machine (see the memory note on font independent golden tests). Needs only
 * [VaultExampleRenderer.render] and [VaultExampleLoader], so it runs unchanged on older commits.
 */
class PalWelleY14ByteIdentityTest :
    FunSpec({
        timeout = 1_800_000L

        val fenced = Regex("```kuml\\s*\\n(.*?)\\n```", RegexOption.DOT_MATCHES_ALL)
        val palDir = File("/Users/irakli/Documents/kUML/Workspaces/personalschleuse-pal-bereich-mixing-asp-81/models")

        fun sha(svg: String): String =
            MessageDigest.getInstance("SHA-256").digest(svg.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

        test("every other diagram renders byte for byte like on master (hash table, compared by hand)") {
            val lines = sortedSetOf<String>()
            for (ex in VaultExampleLoader.loadFromClasspath()) {
                val svg = VaultExampleRenderer.render(script = ex.kumlScript).svg ?: continue
                lines += "vault/${ex.baseName} ${sha(svg)}"
            }
            val resources = File("src/test/resources")
            resources
                .walkTopDown()
                .filter { it.isFile && it.name.endsWith(".kuml.kts") }
                .forEach { f ->
                    val svg = VaultExampleRenderer.render(script = f.readText()).svg ?: return@forEach
                    lines += "fixture/${f.relativeTo(resources).path} ${sha(svg)}"
                }
            if (palDir.isDirectory && System.getenv("CI") == null) {
                palDir
                    .listFiles { f -> f.extension == "md" }
                    .orEmpty()
                    .forEach { f ->
                        val script = fenced.find(f.readText())?.groupValues?.get(1) ?: return@forEach
                        val svg = VaultExampleRenderer.render(script = script).svg ?: return@forEach
                        lines += "pal/${f.nameWithoutExtension} ${sha(svg)}"
                    }
            }
            File("build/sample-output").mkdirs()
            File("build/sample-output/y14-hashes.txt").writeText(lines.joinToString("\n") + "\n")
            println("[welle-y14] ${lines.size} SVG hashes written")
            check(lines.isNotEmpty())
        }
    })
