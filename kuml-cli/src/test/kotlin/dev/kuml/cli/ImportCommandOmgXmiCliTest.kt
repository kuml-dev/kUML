@file:Suppress("ktlint:standard:max-line-length")

package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files

class ImportCommandOmgXmiCliTest :
    FunSpec({
        val emfAvailable =
            try {
                Class.forName("dev.kuml.io.emf.XmiExporter")
                true
            } catch (_: ClassNotFoundException) {
                false
            }

        val classScript =
            """
            classDiagram("Test") {
                val base = classOf("Base")
                val foo = classOf("Foo") {
                    attribute("bar", "String")
                    extends(general = base)
                }
                association(source = foo, target = base)
            }
            """.trimIndent()

        fun workDir(): File = Files.createTempDirectory("kuml-omg-import-").toFile()

        fun captureStderr(block: () -> Unit): String {
            val original = System.err
            val buffer = java.io.ByteArrayOutputStream()
            System.setErr(java.io.PrintStream(buffer, true, Charsets.UTF_8))
            try {
                block()
            } finally {
                System.setErr(original)
            }
            return buffer.toString(Charsets.UTF_8)
        }

        fun exportXmi(
            dir: File,
            vararg options: String,
        ): File {
            val script = dir.resolve("m.kuml.kts").apply { writeText(classScript) }
            val out = dir.resolve("m.xmi")
            val result = KumlCli().test(listOf("export", "--format", "xmi") + options + listOf(script.absolutePath, "-o", out.absolutePath))
            result.statusCode shouldBe 0
            return out
        }

        test("--xmi-dialect omg imports an OMG export into a kUML script") {
            val dir = workDir()
            val xmi = exportXmi(dir, "--xmi-dialect", "omg")
            val out = dir.resolve("back.kuml.kts")
            val result =
                KumlCli().test(
                    listOf("import", "--format", "xmi", "--xmi-dialect", "omg", xmi.absolutePath, "-o", out.absolutePath),
                )
            result.statusCode shouldBe 0
            result.output shouldContain "Imported OMG XMI"
            val script = out.readText()
            script shouldContain "classOf"
            script shouldContain "Foo"
        }

        test("without the option an OMG file is detected from its namespace") {
            val dir = workDir()
            val xmi = exportXmi(dir, "--xmi-dialect", "omg")
            val out = dir.resolve("auto.kuml.kts")
            val result = KumlCli().test(listOf("import", "--format", "xmi", xmi.absolutePath, "-o", out.absolutePath))
            result.statusCode shouldBe 0
            result.output shouldContain "Imported OMG XMI"
        }

        test("the eclipse path is unchanged: with and without --xmi-dialect eclipse the script is byte-identical") {
            if (!emfAvailable) return@test
            val dir = workDir()
            val xmi = exportXmi(dir)
            val plain = dir.resolve("plain.kuml.kts")
            val explicit = dir.resolve("explicit.kuml.kts")
            KumlCli().test(listOf("import", "--format", "xmi", xmi.absolutePath, "-o", plain.absolutePath)).statusCode shouldBe 0
            KumlCli()
                .test(listOf("import", "--format", "xmi", "--xmi-dialect", "eclipse", xmi.absolutePath, "-o", explicit.absolutePath))
                .statusCode shouldBe 0
            plain.readBytes().contentEquals(explicit.readBytes()) shouldBe true
            plain.readText() shouldNotContain "Imported OMG"
        }

        test("--xmi-dialect with another format is a usage error") {
            val dir = workDir()
            val input = dir.resolve("x.arxml").apply { writeText("<AUTOSAR/>") }
            val result = KumlCli().test(listOf("import", "--format", "arxml", "--xmi-dialect", "omg", input.absolutePath))
            result.statusCode shouldBe ExitCodes.USAGE
            dir.resolve("x.kuml.kts").exists() shouldBe false
        }

        test("a hostile file is an import error with exit code 4 and no stack trace") {
            val dir = workDir()
            val input =
                dir.resolve("evil.xmi").apply {
                    writeText(
                        "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]>" +
                            "<xmi:XMI xmlns:xmi=\"http://www.omg.org/spec/XMI/20131001\" xmlns:uml=\"http://www.omg.org/spec/UML/20161101\">&e;</xmi:XMI>",
                    )
                }
            var status = -1
            val stderr =
                captureStderr {
                    status =
                        KumlCli().test(listOf("import", "--format", "xmi", "--xmi-dialect", "omg", input.absolutePath)).statusCode
                }
            status shouldBe ExitCodes.IO_ERROR
            stderr shouldContain "OMG XMI import error"
            stderr shouldNotContain "\tat "
            stderr shouldNotContain "root:"
            dir.resolve("evil.kuml.kts").exists() shouldBe false
        }

        test("what the script printer cannot write is reported on stderr") {
            val dir = workDir()
            val input =
                dir.resolve("pkg.xmi").apply {
                    writeText(
                        "<xmi:XMI xmlns:xmi=\"http://www.omg.org/spec/XMI/20131001\" xmlns:uml=\"http://www.omg.org/spec/UML/20161101\">" +
                            "<uml:Model xmi:type=\"uml:Model\" xmi:id=\"m\" name=\"m\">" +
                            "<packagedElement xmi:type=\"uml:Package\" xmi:id=\"p\" name=\"p\"><packagedElement xmi:type=\"uml:Class\" xmi:id=\"A\" name=\"A\"/></packagedElement>" +
                            "<packagedElement xmi:type=\"uml:StateMachine\" xmi:id=\"s\" name=\"s\"/></uml:Model></xmi:XMI>",
                    )
                }
            var status = -1
            val stderr =
                captureStderr {
                    status = KumlCli().test(listOf("import", "--format", "xmi", input.absolutePath)).statusCode
                }
            status shouldBe 0
            stderr shouldContain "warning: OMG XMI import ("
            stderr shouldContain "uml:StateMachine"
            stderr shouldContain "could not be printed as kUML DSL"
        }

        test("an out-of-memory error during the import is one line on stderr with the I/O exit code") {
            var failure: Throwable? = null
            val stderr =
                captureStderr {
                    failure = runCatching { guardMemory(what = "big.xmi") { throw OutOfMemoryError() } }.exceptionOrNull()
                }
            (failure as com.github.ajalt.clikt.core.ProgramResult).statusCode shouldBe ExitCodes.IO_ERROR
            stderr.trim().lines().size shouldBe 1
            stderr shouldContain "not enough memory to import 'big.xmi'"
            stderr shouldNotContain "\tat "
        }

        test("a b1-like document with repeated annotated elements imports cleanly") {
            val dir = workDir()
            val refs = (1..500).joinToString(" ") { "A" }
            val input =
                dir.resolve("b1.xmi").apply {
                    writeText(
                        "<xmi:XMI xmlns:xmi=\"http://www.omg.org/spec/XMI/20131001\" xmlns:uml=\"http://www.omg.org/spec/UML/20161101\">" +
                            "<uml:Model xmi:type=\"uml:Model\" xmi:id=\"m\" name=\"m\">" +
                            "<packagedElement xmi:type=\"uml:Class\" xmi:id=\"A\" name=\"A\"/>" +
                            "<ownedComment xmi:type=\"uml:Comment\" xmi:id=\"c\" annotatedElement=\"$refs\"><body>note</body></ownedComment>" +
                            "</uml:Model></xmi:XMI>",
                    )
                }
            val out = dir.resolve("b1.kuml.kts")
            KumlCli()
                .test(
                    listOf("import", "--format", "xmi", "--xmi-dialect", "omg", input.absolutePath, "-o", out.absolutePath),
                ).statusCode shouldBe
                0
            out.readText() shouldContain "note"
        }

        test("help lists --xmi-dialect and the scope of the omg import") {
            val output = KumlCli().test(listOf("import", "--help")).output.replace(Regex("\\s+"), " ")
            output shouldContain "--xmi-dialect"
            output shouldContain "stereotype applications"
        }
    })
