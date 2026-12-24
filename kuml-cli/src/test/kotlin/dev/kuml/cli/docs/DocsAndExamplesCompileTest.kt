package dev.kuml.cli.docs

import com.github.ajalt.clikt.testing.test
import dev.kuml.cli.KumlCli
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import java.io.File
import java.nio.file.Files

/**
 * Wave B1 — documentation and examples must not rot: every `*.kuml.kts` example and every `[source,kotlin]` /
 * `[source,kuml]` block of README.adoc and the handbook is run through `kuml validate` (exit 0 required).
 *
 * Blocks that are not standalone scripts (Gradle files, library API code, excerpts) carry `// kuml-test: skip <reason>`
 * on the line directly above `[source,...]` or as the first line of the block. Blocks that are known to be broken
 * but not repaired yet are listed in `docs/known-broken-doc-blocks.txt` (test resources) as `<page>#<index>`:
 * - a block that fails and is NOT listed fails this test (a new defect),
 * - a block that is listed but now passes fails this test too: remove it from the list (the list can only shrink),
 * - the quickstart and the README may never be listed or skipped.
 *
 * The repository root comes from the Gradle system property `kuml.repo.root`.
 */
class DocsAndExamplesCompileTest :
    FunSpec({
        val root = File(requireNotNull(System.getProperty("kuml.repo.root")) { "kuml.repo.root not set" })
        val workDir = Files.createTempDirectory("kuml-docs-blocks-").toFile()

        fun validate(file: File): Pair<Int, String> {
            val r = KumlCli().test(listOf("validate", file.absolutePath, "--no-check-style"))
            return r.statusCode to (r.stderr + r.stdout).lines().take(8).joinToString("\n")
        }

        // ── examples ────────────────────────────────────────────────────────────────────────────────────────
        val exampleDirs =
            listOf("kuml-examples/src/main", "kuml-examples/src/test/resources", "kuml-tests/examples").map { File(root, it) }
        val examples =
            exampleDirs
                .filter { it.isDirectory }
                .flatMap { dir -> dir.walkTopDown().filter { it.isFile && it.name.endsWith(".kuml.kts") }.toList() }
                .sortedBy { it.path }

        context("examples validate with exit 0") {
            test("the example scan is not empty") { examples.size shouldBeGreaterThanOrEqual 50 }
            for (file in examples) {
                test(file.relativeTo(root).path) {
                    val (code, out) = validate(file)
                    check(code == 0) { "kuml validate exited with $code\n$out" }
                }
            }
        }

        // ── documentation blocks ───────────────────────────────────────────────────────────────────────────
        data class Block(
            val page: String,
            val index: Int,
            val text: String,
            val skipReason: String?,
        ) {
            val id: String get() = "$page#$index"
        }

        val blockPattern = Regex("""(?m)^\[source,(?:kotlin|kuml)[^\]]*\]\n----\n(.*?)\n----$""", RegexOption.DOT_MATCHES_ALL)
        val skipPattern = Regex("""//\s*kuml-test:\s*skip\b\s*(.*)""")

        val pages =
            buildList {
                add(File(root, "README.adoc"))
                File(root, "docs/handbook/modules")
                    .walkTopDown()
                    .filter { it.isFile && it.extension == "adoc" && it.path.contains("/pages/") }
                    .sortedBy { it.path }
                    .forEach { add(it) }
            }.distinct()

        val blocks =
            pages.flatMap { page ->
                val text = page.readText()
                blockPattern
                    .findAll(text)
                    .mapIndexed { i, m ->
                        val before =
                            text
                                .substring(0, m.range.first)
                                .trimEnd()
                                .lines()
                                .lastOrNull()
                                .orEmpty()
                        val firstLine =
                            m.groupValues[1]
                                .lines()
                                .firstOrNull()
                                .orEmpty()
                        val reason = (skipPattern.find(before) ?: skipPattern.find(firstLine))?.groupValues?.get(1)?.trim()
                        Block(page = page.relativeTo(root).path, index = i, text = m.groupValues[1], skipReason = reason)
                    }.toList()
            }

        val baselineFile =
            requireNotNull(DocsAndExamplesCompileTest::class.java.getResource("/docs/known-broken-doc-blocks.txt")) {
                "docs/known-broken-doc-blocks.txt missing"
            }
        val knownBroken: Set<String> =
            baselineFile
                .readText()
                .lines()
                .map { it.substringBefore('|').trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .toSet()

        context("documentation blocks") {
            test("the block scan is not empty (quickstart has its 3 blocks)") {
                blocks.size shouldBeGreaterThanOrEqual 150
                blocks.count { it.page.endsWith("quickstart.adoc") } shouldBeGreaterThanOrEqual 3
            }

            test("the quickstart and the README are neither skipped nor listed as known broken") {
                val protected = blocks.filter { it.page.endsWith("ROOT/pages/quickstart.adoc") || it.page == "README.adoc" }
                protected.filter { it.skipReason != null || it.id in knownBroken } shouldBe emptyList()
            }

            test("every entry of the known-broken list names an existing block") {
                val ids = blocks.map { it.id }.toSet()
                (knownBroken - ids) shouldBe emptySet()
            }

            for (block in blocks) {
                if (block.skipReason != null) continue
                test(block.id) {
                    val file = File(workDir, "${block.page.replace('/', '_')}-${block.index}.kuml.kts")
                    file.writeText(block.text + "\n")
                    val (code, out) = validate(file)
                    if (block.id in knownBroken) {
                        check(code != 0) { "${block.id} now validates: remove it from docs/known-broken-doc-blocks.txt" }
                    } else {
                        check(code == 0) { "${block.id}: kuml validate exited with $code\n$out\n--- block ---\n${block.text}" }
                    }
                }
            }
        }

        afterSpec { workDir.deleteRecursively() }
    })
