package dev.kuml.cli

import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.testing.test
import dev.kuml.mcp.examples.StarterExamples
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

class InitCommandTest :
    FunSpec({
        val root: File = Files.createTempDirectory("kuml-init-").toFile()
        afterSpec { root.deleteRecursively() }

        var counter = 0

        fun freshDir(): File = File(root, "d${counter++}").apply { mkdirs() }

        /** The exit code `main` would return: `test()` maps a UsageError to 1. */
        fun exitCode(
            dir: File,
            vararg args: String,
        ): Int =
            try {
                InitCommand(workingDir = dir).parse(args.toList())
                0
            } catch (e: CliktError) {
                exitCodeFor(e)
            }

        fun run(
            dir: File,
            vararg args: String,
        ) = InitCommand(workingDir = dir).test(args.toList())

        fun names(dir: File): List<String> = dir.list().orEmpty().sorted()

        val symlinksSupported =
            runCatching {
                val probe = File(root, "symlink-probe").toPath()
                Files.createSymbolicLink(probe, root.toPath())
                Files.delete(probe)
            }.isSuccess

        fun link(
            from: File,
            to: File,
        ): Path = Files.createSymbolicLink(from.toPath(), to.toPath())

        val default = StarterExamples.script(StarterExamples.DEFAULT_ID)

        context("targets") {
            test("without a target the default template is written into the working directory") {
                val dir = freshDir()
                val r = run(dir)
                r.statusCode shouldBe 0
                names(dir) shouldBe listOf("diagram.kuml.kts")
                File(dir, "diagram.kuml.kts").readText() shouldBe default
                r.stdout shouldContain "Created diagram.kuml.kts (uml/class)"
                r.stdout shouldContain "Next: kuml render diagram.kuml.kts"
            }

            test("an existing directory gets diagram.kuml.kts") {
                val dir = freshDir()
                File(dir, "sub").mkdirs()
                val r = run(dir, "sub/")
                r.statusCode shouldBe 0
                File(dir, "sub/diagram.kuml.kts").readText() shouldBe default
                r.stdout shouldContain "Next: kuml render sub/diagram.kuml.kts"
            }

            test("a file target is used as given, with --type") {
                val dir = freshDir()
                val r = run(dir, "order.kuml.kts", "--type", " Sequence ")
                r.statusCode shouldBe 0
                names(dir) shouldBe listOf("order.kuml.kts")
                File(dir, "order.kuml.kts").readText() shouldBe StarterExamples.script("uml/sequence")
                r.stdout shouldContain "(uml/sequence)"
            }

            test("a full id selects between ambiguous types") {
                val dir = freshDir()
                run(dir, "--type", "c4/component").statusCode shouldBe 0
                File(dir, "diagram.kuml.kts").readText() shouldBe StarterExamples.script("c4/component")
            }

            test("the command is registered on the root command") {
                val dir = freshDir()
                val file = File(dir, "x.kuml.kts")
                KumlCli().test(listOf("init", file.absolutePath)).statusCode shouldBe 0
                file.readText() shouldBe default
            }
        }

        context("existing files") {
            test("without --force the file is kept and the exit code is 4") {
                val dir = freshDir()
                val file = File(dir, "diagram.kuml.kts").apply { writeText("mine") }
                exitCode(dir) shouldBe ExitCodes.IO_ERROR
                val r = run(dir)
                r.statusCode shouldBe ExitCodes.IO_ERROR
                r.stderr shouldContain "--force"
                file.readText() shouldBe "mine"
                names(dir) shouldBe listOf("diagram.kuml.kts")
            }

            test("--force replaces the file and leaves no temporary file") {
                val dir = freshDir()
                val file = File(dir, "diagram.kuml.kts").apply { writeText("mine") }
                run(dir, "--force").statusCode shouldBe 0
                file.readText() shouldBe default
                names(dir) shouldBe listOf("diagram.kuml.kts")
            }

            test("--force also creates a missing file") {
                val dir = freshDir()
                run(dir, "--force").statusCode shouldBe 0
                names(dir) shouldBe listOf("diagram.kuml.kts")
            }
        }

        context("usage errors (2)") {
            val cases =
                mapOf(
                    "unknown type" to listOf("--type", "nope"),
                    "ambiguous type component" to listOf("--type", "component"),
                    "ambiguous type deployment" to listOf("--type", "deployment"),
                    "wrong suffix" to listOf("x.txt"),
                    "plain .kts suffix" to listOf("x.kts"),
                    "no base name" to listOf(".kuml.kts"),
                    "empty target" to listOf(""),
                    "trailing slash without directory" to listOf("nodir/"),
                    "unknown option" to listOf("--bogus"),
                    "--list-types with a target" to listOf("--list-types", "x.kuml.kts"),
                    "--list-types with --type" to listOf("--list-types", "--type", "class"),
                    "--list-types with --force" to listOf("--list-types", "--force"),
                )
            for ((label, args) in cases) {
                test(label) {
                    val dir = freshDir()
                    exitCode(dir, *args.toTypedArray()) shouldBe ExitCodes.USAGE
                    names(dir) shouldBe emptyList()
                }
            }

            test("an ambiguous type names the candidates") {
                val r = run(freshDir(), "--type", "component")
                r.stderr shouldContain "uml/component"
                r.stderr shouldContain "c4/component"
            }
        }

        context("I/O errors (4)") {
            test("a missing parent directory is not created") {
                val dir = freshDir()
                exitCode(dir, "nodir/x.kuml.kts") shouldBe ExitCodes.IO_ERROR
                names(dir) shouldBe emptyList()
            }

            test("diagram.kuml.kts being a directory, also with --force") {
                val dir = freshDir()
                File(dir, "diagram.kuml.kts").mkdirs()
                exitCode(dir) shouldBe ExitCodes.IO_ERROR
                exitCode(dir, "--force") shouldBe ExitCodes.IO_ERROR
                names(File(dir, "diagram.kuml.kts")) shouldBe emptyList()
            }
        }

        // Windows collapses `..` textually itself, so these cases only exist elsewhere.
        val posix = File.separatorChar == '/'

        context("'..' is resolved by the file system, not textually") {
            test("a missing directory before '..' is not skipped").config(enabled = posix) {
                val dir = freshDir()
                exitCode(dir, "nodir/../x.kuml.kts") shouldBe ExitCodes.IO_ERROR
                exitCode(dir, "nodir/../x.kuml.kts", "--force") shouldBe ExitCodes.IO_ERROR
                names(dir) shouldBe emptyList()
            }

            test("'..' after a symlink leads to the parent of the link target").config(
                enabled = posix && symlinksSupported,
            ) {
                val dir = freshDir()
                val other = freshDir()
                File(other, "sub").mkdirs()
                link(File(dir, "link"), File(other, "sub"))
                File(dir, "y.kuml.kts").writeText("mine")
                val r = run(dir, "link/../y.kuml.kts", "--force")
                r.statusCode shouldBe 0
                File(other, "y.kuml.kts").readText() shouldBe default
                File(dir, "y.kuml.kts").readText() shouldBe "mine"
                r.stdout shouldContain "Next: kuml render link/../y.kuml.kts"
            }

            test("'..' through an existing directory works") {
                val dir = freshDir()
                File(dir, "sub").mkdirs()
                run(dir, "sub/../x.kuml.kts").statusCode shouldBe 0
                names(dir) shouldBe listOf("sub", "x.kuml.kts")
            }

            test("a trailing '.' is not a file name") {
                val dir = freshDir()
                exitCode(dir, "x.kuml.kts/.") shouldBe ExitCodes.USAGE
                names(dir) shouldBe emptyList()
            }
        }

        context("symlinks are never written through") {
            for (force in listOf(false, true)) {
                val flags = if (force) arrayOf("--force") else emptyArray()
                val suffix = if (force) " with --force" else ""

                test("link to a file$suffix").config(enabled = symlinksSupported) {
                    val dir = freshDir()
                    val victim = File(freshDir(), "victim.txt").apply { writeText("keep") }
                    val path = link(File(dir, "diagram.kuml.kts"), victim)
                    exitCode(dir, *flags) shouldBe ExitCodes.IO_ERROR
                    exitCode(dir, "diagram.kuml.kts", *flags) shouldBe ExitCodes.IO_ERROR
                    exitCode(dir, ".", *flags) shouldBe ExitCodes.IO_ERROR
                    victim.readText() shouldBe "keep"
                    Files.isSymbolicLink(path) shouldBe true
                }

                test("dangling link$suffix").config(enabled = symlinksSupported) {
                    val dir = freshDir()
                    val missing = File(freshDir(), "missing.txt")
                    link(File(dir, "diagram.kuml.kts"), missing)
                    exitCode(dir, *flags) shouldBe ExitCodes.IO_ERROR
                    exitCode(dir, "diagram.kuml.kts", *flags) shouldBe ExitCodes.IO_ERROR
                    Files.exists(missing.toPath(), LinkOption.NOFOLLOW_LINKS) shouldBe false
                }

                test("link to a directory$suffix").config(enabled = symlinksSupported) {
                    val dir = freshDir()
                    val elsewhere = freshDir()
                    link(File(dir, "sub"), elsewhere)
                    exitCode(dir, "sub", *flags) shouldBe ExitCodes.IO_ERROR
                    exitCode(dir, "sub/", *flags) shouldBe ExitCodes.IO_ERROR
                    exitCode(dir, "sub/.", *flags) shouldBe ExitCodes.IO_ERROR
                    names(elsewhere) shouldBe emptyList()
                }
            }

            test("a symlink further up the path is allowed").config(enabled = symlinksSupported) {
                val dir = freshDir()
                val real = freshDir()
                File(real, "inner").mkdirs()
                link(File(dir, "up"), real)
                run(dir, "up/inner/x.kuml.kts").statusCode shouldBe 0
                File(real, "inner/x.kuml.kts").readText() shouldBe default
            }
        }

        context("output") {
            test("--list-types lists every id and marks the default") {
                val dir = freshDir()
                val r = run(dir, "--list-types")
                r.statusCode shouldBe 0
                StarterExamples.all().forEach { r.stdout shouldContain it.id }
                r.stdout.lines().single { it.startsWith("uml/class ") } shouldContain "(default)"
                names(dir) shouldBe emptyList()
            }

            test("control characters in the target are not echoed") {
                val dir = freshDir()
                val r = run(dir, "a\u001b[31m.txt")
                r.output shouldNotContain "\u001b"
                InitTargetWriter.printable("a\u001b\u202eb") shouldBe "a  b"
            }

            test("the next step quotes a path with a space") {
                val r = run(freshDir(), "my order.kuml.kts")
                r.statusCode shouldBe 0
                r.stdout shouldContain "Next: kuml render ${shellQuote(path = "my order.kuml.kts")}"
            }

            test("shellQuote") {
                shellQuote(path = "docs/diagram.kuml.kts", windows = false) shouldBe "docs/diagram.kuml.kts"
                shellQuote(path = "my order.kuml.kts", windows = false) shouldBe "'my order.kuml.kts'"
                shellQuote(path = "it's.kuml.kts", windows = false) shouldBe "'it'\\''s.kuml.kts'"
                shellQuote(path = "\$(x).kuml.kts", windows = false) shouldBe "'\$(x).kuml.kts'"
                shellQuote(path = "-x.kuml.kts", windows = false) shouldBe "./-x.kuml.kts"
                shellQuote(path = "C:\\tmp\\a.kuml.kts", windows = true) shouldBe "C:\\tmp\\a.kuml.kts"
                shellQuote(path = "my order.kuml.kts", windows = true) shouldBe "\"my order.kuml.kts\""
            }
        }
    })
