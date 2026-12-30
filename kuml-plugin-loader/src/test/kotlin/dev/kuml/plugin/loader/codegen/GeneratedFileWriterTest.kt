package dev.kuml.plugin.loader.codegen

import dev.kuml.codegen.api.CodeGenerationException
import dev.kuml.plugin.api.codegen.GeneratedFile
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files
import java.text.Normalizer

class GeneratedFileWriterTest :
    FunSpec({
        lateinit var root: File
        lateinit var out: File
        lateinit var outside: File
        val writer = GeneratedFileWriter()

        beforeEach {
            root = Files.createTempDirectory("kuml-writer-test").toFile()
            out = File(root, "out")
            outside = File(root, "outside").apply { mkdirs() }
        }
        afterEach { root.deleteRecursively() }

        fun file(
            path: String,
            content: String = "x",
        ) = GeneratedFile(path = path, content = content)

        fun rejected(
            vararg files: GeneratedFile,
            with: GeneratedFileWriter = writer,
        ): String = shouldThrow<CodeGenerationException> { with.write(files = files.toList(), outputDir = out) }.message!!

        fun link(
            link: File,
            target: File,
        ): Boolean = runCatching { Files.createSymbolicLink(link.toPath(), target.toPath()) }.isSuccess

        test("writes nested UTF-8 files and returns them in input order") {
            val files = writer.write(files = listOf(file("z/y/Ü.txt", "Grüße 🚀"), file("a.txt")), outputDir = out)

            files shouldBe listOf(File(out, "z/y/Ü.txt"), File(out, "a.txt"))
            files.first().readText() shouldBe "Grüße 🚀"
        }

        test("an existing file is replaced by shorter content") {
            writer.write(files = listOf(file("a.txt", "a long content")), outputDir = out)
            writer.write(files = listOf(file("a.txt", "b")), outputDir = out)

            File(out, "a.txt").readText() shouldBe "b"
        }

        test("an empty result creates the output directory") {
            writer.write(files = emptyList(), outputDir = out) shouldBe emptyList()
            out.isDirectory shouldBe true
        }

        test("the output directory itself may be a symbolic link") {
            val alias = File(root, "alias")
            if (link(alias, outside)) {
                writer.write(files = listOf(file("a/b.txt")), outputDir = alias)

                File(outside, "a/b.txt").readText() shouldBe "x"
            }
        }

        listOf(
            "",
            "/etc/x",
            "../x",
            "a/../../x",
            "a/./b",
            "a//b",
            "a/",
            ".",
            "..",
            "..\\x",
            "C:/x",
            "C:x",
            "x:ads",
            "a*b",
            "a?b",
            "a\"b",
            "a<b",
            "a>b",
            "a|b",
            "a\u0000b",
            "a\nb",
            "a\uD800b",
            "NUL.txt",
            "a/con",
            "COM1 .txt",
            "a./b",
            "a /b",
            "a.",
            "a".repeat(256),
            "é".repeat(128),
            "a/".repeat(600) + "b",
        ).forEachIndexed { index, path ->
            test("path #$index is rejected and nothing is written") {
                rejected(file("ok.txt"), file(path))

                out.exists() shouldBe false
            }
        }

        test("the longest allowed segment is written") {
            writer.write(files = listOf(file("a".repeat(255))), outputDir = out)
        }

        test("duplicate paths are rejected, also by case and Unicode normalisation") {
            rejected(file("a.txt"), file("a.txt")) shouldContain "Duplicate"
            rejected(file("Dir/A.txt"), file("dir/a.TXT")) shouldContain "Duplicate"
            val nfc = Normalizer.normalize("é.txt", Normalizer.Form.NFC)
            val nfd = Normalizer.normalize("é.txt", Normalizer.Form.NFD)
            rejected(file(nfc), file(nfd)) shouldContain "Duplicate"
            out.exists() shouldBe false
        }

        test("a path cannot be both a file and a directory") {
            rejected(file("a"), file("a/b"))
            rejected(file("a/b"), file("A"))
            out.exists() shouldBe false
        }

        test("the file count limit is exact") {
            val limited = GeneratedFileWriter(GeneratedFileWriter.Limits(maxFiles = 2))
            limited.write(files = listOf(file("a"), file("b")), outputDir = out)

            rejected(file("a"), file("b"), file("c"), with = limited) shouldContain "more than 2 files"
        }

        test("the file size limit counts bytes, not characters") {
            val limited = GeneratedFileWriter(GeneratedFileWriter.Limits(maxFileBytes = 4))
            limited.write(files = listOf(file("a", "éé")), outputDir = out)

            rejected(file("b", "ééé"), with = limited) shouldContain "larger than 4 bytes"
            rejected(file("b", "12345"), with = limited) shouldContain "larger than 4 bytes"
            File(out, "b").exists() shouldBe false
        }

        test("the total size limit is exact") {
            val limited = GeneratedFileWriter(GeneratedFileWriter.Limits(maxTotalBytes = 4))
            limited.write(files = listOf(file("a", "12"), file("b", "34")), outputDir = out)

            rejected(file("c", "12"), file("d", "345"), with = limited) shouldContain "in total"
            File(out, "c").exists() shouldBe false
        }

        test("a symbolic link as parent directory is not followed") {
            out.mkdirs()
            if (link(File(out, "sub"), outside)) {
                rejected(file("sub/a.txt")) shouldContain "link"

                outside.list()!!.toList() shouldBe emptyList()
            }
        }

        test("a symbolic link as target is not followed and the outside file keeps its content") {
            out.mkdirs()
            val victim = File(outside, "victim").apply { writeText("keep") }
            if (link(File(out, "a.txt"), victim)) {
                rejected(file("a.txt", "overwritten")) shouldContain "link"

                victim.readText() shouldBe "keep"
            }
        }

        test("a dangling symbolic link does not create the outside file") {
            out.mkdirs()
            val missing = File(outside, "missing")
            if (link(File(out, "a.txt"), missing)) {
                rejected(file("a.txt")) shouldContain "link"

                missing.exists() shouldBe false
            }
        }

        test("a symbolic link that stays inside the output directory is rejected too") {
            File(out, "real").mkdirs()
            if (link(File(out, "alias"), File(out, "real"))) {
                rejected(file("alias/a.txt")) shouldContain "link"
            }
        }

        test("a directory as target and a file as parent are rejected") {
            File(out, "dir").mkdirs()
            File(out, "plain").writeText("x")

            rejected(file("dir")) shouldContain "not a regular file"
            rejected(file("plain/a")) shouldContain "not a directory"
        }

        test("messages contain no raw control characters") {
            val message = rejected(file("\u001b[2Jevil\u202e"))

            message shouldNotContain "\u001b"
            message shouldNotContain "\u202e"
        }

        test("a conflict at a later file leaves the earlier existing files unchanged") {
            File(out, "a.txt").apply { parentFile.mkdirs() }.writeText("old")
            File(out, "dir").mkdirs()

            rejected(file("a.txt", "new"), file("dir", "x")) shouldContain "not a regular file"
            File(out, "a.txt").readText() shouldBe "old"

            if (link(File(out, "ln"), File(outside, "evil.txt"))) {
                rejected(file("a.txt", "new"), file("ln", "x")) shouldContain "goes through a link"
                File(out, "a.txt").readText() shouldBe "old"
                File(outside, "evil.txt").exists() shouldBe false
            }
        }
    })
