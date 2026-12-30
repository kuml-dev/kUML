package dev.kuml.codegen.api

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File
import java.nio.file.Files

class SafeOutputTest :
    FunSpec({
        lateinit var root: File
        lateinit var out: File
        lateinit var outside: File

        // Without the right to create symbolic links (Windows) the link tests show as skipped.
        val linksSupported =
            run {
                val dir = Files.createTempDirectory("kuml-link-probe")
                val supported = runCatching { Files.createSymbolicLink(dir.resolve("l"), dir.resolve("t")) }.isSuccess
                dir.toFile().deleteRecursively()
                supported
            }

        beforeEach {
            root = Files.createTempDirectory("kuml-safe-output-test").toFile()
            out = File(root, "out").apply { mkdirs() }
            outside = File(root, "outside").apply { mkdirs() }
        }
        afterEach { root.deleteRecursively() }

        fun link(
            name: String,
            target: File,
        ) {
            Files.createSymbolicLink(File(out, name).toPath(), target.toPath())
        }

        fun rejected(relative: String): String =
            shouldThrow<UnsafeGeneratedNameException> { SafeOutput.resolveInside(root = out, relative = relative) }.message!!

        test("a new file and a nested new file are allowed") {
            SafeOutput.resolveInside(root = out, relative = "A.kt") shouldBe File(out, "A.kt")
            SafeOutput.resolveInside(root = out, relative = "a/b/A.kt") shouldBe File(out, "a/b/A.kt")
        }

        test("leaving the root with .. is rejected") {
            rejected("../x")
            rejected("a/../../x")
        }

        test("a dangling file link is rejected, whether it points outside or inside").config(enabled = linksSupported) {
            link(name = "A.kt", target = File(outside, "evil.kt"))
            link(name = "B.kt", target = File(out, "missing.kt"))

            rejected("A.kt") shouldContain "dangling link"
            rejected("B.kt") shouldContain "dangling link"
        }

        test("a dangling directory link and a dangling link in the middle are rejected").config(enabled = linksSupported) {
            link(name = "dir", target = File(outside, "missing"))
            File(out, "a").mkdirs()
            Files.createSymbolicLink(File(out, "a/mid").toPath(), File(outside, "gone").toPath())

            rejected("dir/A.kt")
            rejected("a/mid/A.kt")
        }

        test("a link loop is rejected").config(enabled = linksSupported) {
            link(name = "one", target = File(out, "two"))
            link(name = "two", target = File(out, "one"))

            shouldThrow<Exception> { SafeOutput.resolveInside(root = out, relative = "one") }
        }

        test("a resolvable link inside the root is allowed, one pointing outside is not").config(enabled = linksSupported) {
            val inside = File(out, "real").apply { mkdirs() }
            link(name = "in", target = inside)
            link(name = "away", target = outside)

            SafeOutput.resolveInside(root = out, relative = "in/A.kt") shouldBe File(out, "in/A.kt")
            rejected("away/A.kt") shouldContain "escapes"
        }
    })
