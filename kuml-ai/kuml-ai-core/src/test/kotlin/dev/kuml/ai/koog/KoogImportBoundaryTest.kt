package dev.kuml.ai.koog

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import java.io.File
import java.nio.file.Files

/**
 * Wave K1 architecture test (ADR-0017): only the Koog adapter zone may import Koog.
 *
 * Source scan, no ArchUnit/Konsist. Scans `import` lines only — the `"ai.koog"` strings pinned by
 * the `LoggingSecurityPinsTest`s are not imports and are never matched. Test sources
 * (`src/test`, `src/jvmTest`) are deliberately exempt: tests may construct Koog stubs.
 *
 * The whitelist below is the explicit list of remaining Koog users. Every entry carries its
 * reason and the wave that removes it. A stale entry (file gone, or no longer importing Koog)
 * fails the test, so the whitelist can only shrink.
 */
class KoogImportBoundaryTest :
    FunSpec({

        val koogImport = Regex("""^\s*import\s+(ai\.koog|de\.betchvaia\.koog)\.""", RegexOption.MULTILINE)

        /** Repo-relative path prefix (ends with `/`) or exact file path, mapped to its reason. */
        val whitelist: Map<String, String> =
            linkedMapOf(
                "kuml-ai/kuml-ai-core/src/main/kotlin/dev/kuml/ai/koog/" to
                    "The adapter package itself — the only intended Koog zone.",
                "kuml-ai/kuml-ai-core/src/main/kotlin/dev/kuml/ai/provider/KumlLlmProvider.kt" to
                    "Holds the internal Koog provider + client factory fields of a provider (never public API).",
                "kuml-ai/kuml-ai-core/src/main/kotlin/dev/kuml/ai/KumlAiExecutor.kt" to
                    "Public Prompt/Message/StreamFrame/ToolDescriptor signatures until wave K2.",
                "kuml-ai/kuml-ai-tools/src/main/" to
                    "Annotation-driven tool classes (@Tool/@LLMDescription/ToolSet reflection); needs a redesign, K2/K3.",
                "kuml-desktop/src/jvmMain/kotlin/dev/kuml/desktop/ai/AgentRunner.kt" to
                    "Agent tool loop on Koog Prompt/Message/ToolRegistry until wave K2.",
                "kuml-desktop/src/jvmMain/kotlin/dev/kuml/desktop/ai/AiPanelState.kt" to
                    "Carries the executorFn(Prompt, LLModel) test seam of the agent loop until wave K2.",
                "kuml-desktop/src/jvmMain/kotlin/dev/kuml/desktop/ai/KumlAgentOrchestrator.kt" to
                    "Multi-agent orchestration on Koog Prompt/Message until wave K2.",
                "kuml-desktop/src/jvmMain/kotlin/dev/kuml/desktop/ai/KumlSpecialistAgent.kt" to
                    "Specialist agent on Koog Prompt/Message/LLModel until wave K2.",
            )

        val scanRoots = listOf("kuml-ai", "kuml-desktop/src")

        fun findRepoRoot(): File {
            var dir: File? = File(System.getProperty("user.dir")).absoluteFile
            while (dir != null) {
                if (File(dir, "settings.gradle.kts").isFile) return dir
                dir = dir.parentFile
            }
            error("settings.gradle.kts not found above ${System.getProperty("user.dir")}")
        }

        fun isTestSource(relative: String): Boolean = "/src/test/" in relative || "/src/jvmTest/" in relative

        fun isBuildOutput(relative: String): Boolean = relative.split('/').any { it == "build" || it == "bin" }

        fun isWhitelisted(relative: String): Boolean =
            whitelist.keys.any {
                if (it.endsWith("/")) {
                    relative.startsWith(it)
                } else {
                    relative ==
                        it
                }
            }

        /** Returns the repo-relative paths of non-test `.kt` files under [roots] that import Koog without being whitelisted. */
        fun violations(
            repoRoot: File,
            roots: List<String>,
            allowed: (String) -> Boolean,
        ): List<String> =
            roots
                .map { File(repoRoot, it) }
                .filter { it.isDirectory }
                .flatMap { root -> root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
                .map { it.relativeTo(repoRoot).invariantSeparatorsPath to it }
                .filter { (relative, _) -> !isBuildOutput(relative) && !isTestSource(relative) }
                .filter { (_, file) -> koogImport.containsMatchIn(file.readText()) }
                .map { it.first }
                .filterNot(allowed)
                .sorted()

        test("only whitelisted files import Koog") {
            violations(findRepoRoot(), scanRoots, ::isWhitelisted).shouldBeEmpty()
        }

        test("whitelist has no stale entries") {
            val root = findRepoRoot()
            for ((entry, _) in whitelist) {
                val file = File(root, entry)
                if (entry.endsWith("/")) {
                    check(file.isDirectory) { "Stale whitelist entry (directory missing): $entry" }
                } else {
                    check(file.isFile) { "Stale whitelist entry (file missing): $entry" }
                    check(koogImport.containsMatchIn(file.readText())) {
                        "Stale whitelist entry (no Koog import any more — remove it): $entry"
                    }
                }
            }
        }

        test("kuml-ai-spi stays Koog-free: no Koog imports and no Koog dependency") {
            val root = findRepoRoot()
            violations(root, listOf("kuml-ai/kuml-ai-spi"), allowed = { false }).shouldBeEmpty()
            val buildFile = File(root, "kuml-ai/kuml-ai-spi/build.gradle.kts").readText()
            buildFile.contains("koog") shouldBe false
        }

        test("the scanner flags a synthetic file with a Koog import") {
            val tmp = Files.createTempDirectory("koog-boundary-scan").toFile()
            try {
                val dir = File(tmp, "kuml-ai/some-module/src/main/kotlin").apply { mkdirs() }
                File(dir, "Leak.kt").writeText("package x\n\nimport ai.koog.prompt.llm.LLModel\n\nclass Leak\n")
                File(dir, "Clean.kt").writeText("package x\n\nval s = \"ai.koog\" // string pin, not an import\n")
                File(dir, "Betchvaia.kt").writeText("package x\n\nimport de.betchvaia.koog.gonka.GonkaAuth\n")
                val found = violations(tmp, listOf("kuml-ai"), allowed = { false })
                found shouldBe
                    listOf(
                        "kuml-ai/some-module/src/main/kotlin/Betchvaia.kt",
                        "kuml-ai/some-module/src/main/kotlin/Leak.kt",
                    )
                // A test-source path is exempt.
                val testDir = File(tmp, "kuml-ai/some-module/src/test/kotlin").apply { mkdirs() }
                File(testDir, "T.kt").writeText("import ai.koog.prompt.llm.LLModel\n")
                violations(tmp, listOf("kuml-ai"), allowed = { false }).size shouldBe 2
            } finally {
                tmp.deleteRecursively()
            }
        }
    })
