package dev.kuml.plugin.loader.reverse

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

class SourceFileCollectorTest :
    FunSpec({
        lateinit var base: File
        lateinit var root: File

        beforeEach {
            base = Files.createTempDirectory("kuml-collect-test").toFile()
            root = File(base, "root").apply { mkdirs() }
        }
        afterEach { base.deleteRecursively() }

        fun file(
            path: String,
            content: String = "x",
            parent: File = root,
        ): File =
            File(parent, path).apply {
                parentFile.mkdirs()
                writeText(content)
            }

        fun collect(
            vararg roots: File = arrayOf(root),
            limits: SourceFileCollector.Limits = SourceFileCollector.Limits(),
        ) = SourceFileCollector(limits).collect(roots = roots.map { it.toPath() }) { it.endsWith(".txt") }

        fun SourceFileCollector.Collected.paths() = files.map { it.path }

        fun SourceFileCollector.Collected.codes() = diagnostics.map { it.code }

        fun link(
            at: File,
            to: File,
        ): Boolean = runCatching { Files.createSymbolicLink(at.toPath(), to.toPath()) }.isSuccess

        test("relative paths use slashes and are sorted") {
            file("z.txt", "last")
            file("a/b/c.txt", "deep")
            file("a.txt")
            file("skipped.md")

            val result = collect()

            result.paths() shouldBe listOf("a.txt", "a/b/c.txt", "z.txt")
            result.files.first { it.path == "a/b/c.txt" }.content shouldBe "deep"
            result.diagnostics.shouldBeEmpty()
        }

        test("a file as root is taken with its name") {
            val single = file("one.txt", "1")

            collect(single).paths() shouldBe listOf("one.txt")
            collect(file("other.md")).paths().shouldBeEmpty()
        }

        test("a missing root is reported and the others are read") {
            file("a.txt")

            val result = collect(File(base, "nope"), root)

            result.paths() shouldBe listOf("a.txt")
            result.codes() shouldBe listOf("REV-PLUG-006")
        }

        test("overlapping roots yield no duplicates, equal relative paths in two roots both count") {
            file("sub/a.txt", "first")
            val other = File(base, "other").apply { mkdirs() }
            file("a.txt", "second", parent = other)

            collect(root, File(root, "sub")).paths() shouldBe listOf("sub/a.txt")
            collect(File(root, "sub"), other).files.map { it.path to it.content } shouldBe
                listOf("a.txt" to "first", "a.txt" to "second")
        }

        test("the file limit keeps the first paths") {
            listOf("d.txt", "b.txt", "c/x.txt", "a.txt").forEach { file(it) }

            val result = collect(limits = SourceFileCollector.Limits(maxFiles = 2))

            result.paths() shouldBe listOf("a.txt", "b.txt")
            result.codes() shouldBe listOf("REV-PLUG-001")
        }

        test("a file of exactly the size limit is read, one byte more is skipped") {
            file("exact.txt", "1234")
            file("over.txt", "12345")

            val result = collect(limits = SourceFileCollector.Limits(maxFileBytes = 4))

            result.paths() shouldBe listOf("exact.txt")
            result.codes() shouldBe listOf("REV-PLUG-003")
            result.diagnostics.single().file shouldBe "over.txt"
        }

        test("the total size limit ends the run across roots") {
            file("a.txt", "1234")
            file("b.txt", "1234")
            val other = File(base, "other").apply { mkdirs() }
            file("c.txt", "1", parent = other)

            val result = collect(root, other, limits = SourceFileCollector.Limits(maxTotalBytes = 6))

            result.paths() shouldBe listOf("a.txt")
            result.codes() shouldBe listOf("REV-PLUG-002")
        }

        test("too many directory entries are reported") {
            repeat(10) { file("f$it.txt") }

            val result = collect(limits = SourceFileCollector.Limits(maxVisitedEntries = 3))

            result.files shouldHaveSize 3
            result.codes() shouldBe listOf("REV-PLUG-009")
        }

        test("messages about single entries are capped") {
            repeat(5) { file("f$it.txt", "too long") }

            val result = collect(limits = SourceFileCollector.Limits(maxFileBytes = 1, maxDiagnostics = 2))

            result.codes() shouldBe listOf("REV-PLUG-003", "REV-PLUG-003", "REV-PLUG-008")
            result.diagnostics.last().message shouldBe "3 further messages omitted."
        }

        test("links below the root are not followed, neither outwards nor inwards") {
            val outside = File(base, "outside").apply { mkdirs() }
            file("secret.txt", "secret", parent = outside)
            file("dir/real.txt")
            val linked =
                link(File(root, "file-out.txt"), File(outside, "secret.txt")) &&
                    link(File(root, "dir-out"), outside) &&
                    link(File(root, "file-in.txt"), File(root, "dir/real.txt")) &&
                    link(File(root, "dir-in"), File(root, "dir")) &&
                    link(File(root, "dir/cycle"), root)

            val result = collect()

            result.paths() shouldBe listOf("dir/real.txt")
            if (linked) {
                result.codes().distinct() shouldBe listOf("REV-PLUG-004")
                result.diagnostics.map { it.file } shouldContainExactlyInAnyOrder
                    listOf("file-out.txt", "dir-out", "file-in.txt", "dir-in", "dir/cycle")
            }
        }

        test("a root that is a link is followed") {
            file("a.txt")
            val alias = File(base, "alias")
            if (link(alias, root)) collect(alias).paths() shouldBe listOf("a.txt")
        }

        test("invalid UTF-8 is replaced and reported, a byte order mark is removed") {
            File(root, "latin.txt").writeBytes(byteArrayOf('a'.code.toByte(), 0xE4.toByte(), 'b'.code.toByte()))
            File(root, "bom.txt").writeBytes(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte(), 'x'.code.toByte()))

            val result = collect()

            result.files.map { it.content } shouldBe listOf("x", "a\uFFFDb")
            result.codes() shouldBe listOf("REV-PLUG-005")
        }

        test("messages hold sanitised relative paths only") {
            val created = runCatching { file("e\u001b[2J.txt", "too long") }.isSuccess
            file("sub/big.txt", "too long")

            val result = collect(root, File(base, "nope"), limits = SourceFileCollector.Limits(maxFileBytes = 1))

            result.diagnostics shouldHaveSize if (created) 3 else 2
            val absolute = listOf(base.absolutePath, base.canonicalPath)
            result.diagnostics.forEach { diagnostic ->
                val text = diagnostic.message + " " + diagnostic.file
                absolute.forEach { text shouldNotContain it }
                text shouldNotContain "\u001b"
            }
        }

        test("an unreadable directory is reported and the walk goes on") {
            file("locked/a.txt")
            file("b.txt")
            val locked: Path = File(root, "locked").toPath()
            val changed = locked.toFile().setReadable(false, false)
            try {
                val result = collect()
                // Not true for a privileged user or on file systems without read permissions.
                if (changed && !Files.isReadable(locked)) {
                    result.paths() shouldBe listOf("b.txt")
                    result.codes() shouldBe listOf("REV-PLUG-006")
                }
            } finally {
                locked.toFile().setReadable(true, false)
            }
        }
    })
