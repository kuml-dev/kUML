package dev.kuml.codegen.m2m

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files

class GeneratedFileWriterTest :
    FunSpec({

        fun tempDir() = Files.createTempDirectory("kuml-writer-test").toFile().also { it.deleteOnExit() }

        test("writes files in sorted order including subdirectories") {
            val dir = tempDir()
            val written =
                GeneratedFileWriter.write(
                    files =
                        listOf(
                            GeneratedFile(relativePath = "b/B.kt", content = "b"),
                            GeneratedFile(relativePath = "a.kt", content = "a"),
                        ),
                    outputDir = dir,
                    rejectDuplicates = true,
                )
            written.map { it.relativeTo(dir).invariantSeparatorsPath } shouldBe listOf("a.kt", "b/B.kt")
            dir.resolve("b/B.kt").readText() shouldBe "b"
        }

        test("rejects traversal and absolute paths and writes nothing") {
            val dir = tempDir()
            val parent = dir.resolve("out")
            shouldThrow<IllegalArgumentException> {
                GeneratedFileWriter.write(
                    files =
                        listOf(
                            GeneratedFile(relativePath = "ok.kt", content = "x"),
                            GeneratedFile(relativePath = "../x", content = "y"),
                        ),
                    outputDir = parent,
                    rejectDuplicates = false,
                )
            }.message!! shouldContain "escapes"
            shouldThrow<IllegalArgumentException> {
                GeneratedFileWriter.write(
                    files = listOf(GeneratedFile(relativePath = "/etc/x", content = "y")),
                    outputDir = parent,
                    rejectDuplicates = false,
                )
            }
            shouldThrow<IllegalArgumentException> {
                GeneratedFileWriter.write(
                    files = listOf(GeneratedFile(relativePath = "a/../../x", content = "y")),
                    outputDir = parent,
                    rejectDuplicates = false,
                )
            }
            parent.exists() shouldBe false
            dir.resolve("x").exists() shouldBe false
        }

        test("duplicates are an error only when requested") {
            val dir = tempDir()
            val files = listOf(GeneratedFile(relativePath = "A.kt", content = "1"), GeneratedFile(relativePath = "A.kt", content = "2"))
            shouldThrow<IllegalArgumentException> {
                GeneratedFileWriter.write(files = files, outputDir = dir, rejectDuplicates = true)
            }.message!! shouldContain "A.kt"
            GeneratedFileWriter.write(files = files, outputDir = dir, rejectDuplicates = false)
            dir.resolve("A.kt").readText() shouldBe "2"
        }

        val posix = !System.getProperty("os.name").startsWith("Windows")

        fun write(
            dir: java.io.File,
            vararg files: Pair<String, String>,
        ) = GeneratedFileWriter.write(
            files = files.map { GeneratedFile(relativePath = it.first, content = it.second) },
            outputDir = dir,
            rejectDuplicates = true,
        )

        fun link(
            from: java.io.File,
            to: java.io.File,
        ) = Files.createSymbolicLink(from.toPath(), to.toPath())

        test("a link to a file outside the output directory is rejected").config(enabled = posix) {
            val dir = tempDir()
            val out = dir.resolve("out").apply { mkdirs() }
            val outside = dir.resolve("outside.kt").apply { writeText("keep") }
            link(from = out.resolve("A.kt"), to = outside)
            shouldThrow<IllegalArgumentException> { write(out, "A.kt" to "new") }.message!! shouldContain "link"
            outside.readText() shouldBe "keep"
        }

        test("a link to a directory outside the output directory is rejected").config(enabled = posix) {
            val dir = tempDir()
            val out = dir.resolve("out").apply { mkdirs() }
            val outside = dir.resolve("outside").apply { mkdirs() }
            link(from = out.resolve("sub"), to = outside)
            shouldThrow<IllegalArgumentException> { write(out, "sub/A.kt" to "new") }
            shouldThrow<IllegalArgumentException> { write(out, "sub/deeper/A.kt" to "new") }
            outside.list()!!.toList() shouldBe emptyList<String>()
        }

        test("a dangling link is rejected and creates nothing").config(enabled = posix) {
            val dir = tempDir()
            val out = dir.resolve("out").apply { mkdirs() }
            val outside = dir.resolve("missing.kt")
            link(from = out.resolve("A.kt"), to = outside)
            shouldThrow<IllegalArgumentException> { write(out, "A.kt" to "new") }
            outside.exists() shouldBe false
        }

        test("a link that stays inside the output directory is rejected too").config(enabled = posix) {
            val out = tempDir()
            val real = out.resolve("real.kt").apply { writeText("keep") }
            link(from = out.resolve("A.kt"), to = real)
            shouldThrow<IllegalArgumentException> { write(out, "A.kt" to "new") }
            real.readText() shouldBe "keep"
        }

        test("a conflict at the second file leaves the first one unchanged").config(enabled = posix) {
            val dir = tempDir()
            val out = dir.resolve("out").apply { mkdirs() }
            out.resolve("a.kt").writeText("old")
            link(from = out.resolve("b.kt"), to = dir.resolve("outside.kt"))
            shouldThrow<IllegalArgumentException> { write(out, "a.kt" to "new", "b.kt" to "new") }
            out.resolve("a.kt").readText() shouldBe "old"
        }

        test("a directory in the place of a file, and the reverse, are rejected") {
            val out = tempDir()
            out.resolve("A.kt").mkdirs()
            out.resolve("file").writeText("x")
            shouldThrow<IllegalArgumentException> { write(out, "A.kt" to "new") }
            shouldThrow<IllegalArgumentException> { write(out, "file/B.kt" to "new") }
        }

        test("the output directory itself may be a link").config(enabled = posix) {
            val dir = tempDir()
            val real = dir.resolve("real").apply { mkdirs() }
            val out = dir.resolve("linked")
            link(from = out, to = real)
            val written = write(out, "sub/A.kt" to "new")
            written shouldBe listOf(out.absoluteFile.resolve("sub/A.kt"))
            real.resolve("sub/A.kt").readText() shouldBe "new"
        }

        test("an existing file is overwritten and truncated, a/../b.kt stays allowed") {
            val out = tempDir()
            out.resolve("b.kt").writeText("a much longer old content")
            write(out, "a/../b.kt" to "new")
            out.resolve("b.kt").readText() shouldBe "new"
        }
    })
