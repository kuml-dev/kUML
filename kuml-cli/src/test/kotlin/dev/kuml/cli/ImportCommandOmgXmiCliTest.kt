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
                            "<packagedElement xmi:type=\"uml:Activity\" xmi:id=\"s\" name=\"s\"/></uml:Model></xmi:XMI>",
                    )
                }
            var status = -1
            val stderr =
                captureStderr {
                    status = KumlCli().test(listOf("import", "--format", "xmi", input.absolutePath)).statusCode
                }
            status shouldBe 0
            stderr shouldContain "warning: OMG XMI import ("
            stderr shouldContain "uml:Activity"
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
            output shouldContain "state machines"
            output shouldContain "one script per state machine"
        }

        // ── state machines ────────────────────────────────────────────────────────

        val orderLifecycle =
            """
            stateDiagram("Order Lifecycle") {
                val init = initialState()
                val draft = state(name = "Draft") { entry = "validate()" }
                val confirmed = state(name = "Confirmed") { entry = "reserveStock()" }
                val processing = compositeState(name = "Processing") {
                    state(name = "Picking")
                    state(name = "Packing")
                }
                val paymentCheck = choice(name = "PaymentOK?")
                val cancelled = finalState(name = "Cancelled")
                val completed = finalState(name = "Completed")
                transition(source = init, target = draft)
                transition(source = draft, target = confirmed) { trigger = "confirm()"; guard = "[isValid]" }
                transition(source = confirmed, target = paymentCheck) { trigger = "submitPayment()" }
                transition(source = paymentCheck, target = processing) { guard = "[paid]" }
                transition(source = paymentCheck, target = cancelled) { guard = "[failed]"; effect = "refund()" }
                transition(source = processing, target = completed) { trigger = "delivered()" }
                transition(source = processing.substates[0], target = processing.substates[1]) { trigger = "picked()" }
            }
            """.trimIndent()

        fun omgDocument(vararg members: String) =
            "<xmi:XMI xmlns:xmi=\"http://www.omg.org/spec/XMI/20131001\" xmlns:uml=\"http://www.omg.org/spec/UML/20161101\">" +
                "<uml:Model xmi:type=\"uml:Model\" xmi:id=\"m\" name=\"m\">${members.joinToString("")}</uml:Model></xmi:XMI>"

        fun machineXml(
            id: String,
            name: String,
        ) =
            "<packagedElement xmi:type=\"uml:StateMachine\" xmi:id=\"$id\" name=\"$name\"><region xmi:type=\"uml:Region\" xmi:id=\"$id.r\">" +
                "<subvertex xmi:type=\"uml:Pseudostate\" xmi:id=\"$id.i\" kind=\"initial\"/>" +
                "<subvertex xmi:type=\"uml:State\" xmi:id=\"$id.a\" name=\"A\"/>" +
                "<transition xmi:type=\"uml:Transition\" xmi:id=\"$id.t\"><source xmi:idref=\"$id.i\"/><target xmi:idref=\"$id.a\"/></transition>" +
                "</region></packagedElement>"

        fun render(script: File): File {
            val svg = File(script.parentFile, script.name.removeSuffix(".kuml.kts") + ".svg")
            val result = KumlCli().test(listOf("render", script.absolutePath, "--format", "svg", "--output", svg.absolutePath))
            result.statusCode shouldBe 0
            svg.exists() shouldBe true
            (svg.length() > 0) shouldBe true
            return svg
        }

        test("a state machine export imports into one stateDiagram script that renders") {
            val dir = workDir()
            val script = dir.resolve("order.kuml.kts").apply { writeText(orderLifecycle) }
            val xmi = dir.resolve("order.xmi")
            KumlCli()
                .test(
                    listOf("export", "--format", "xmi", "--xmi-dialect", "omg", script.absolutePath, "-o", xmi.absolutePath),
                ).statusCode shouldBe
                0
            val out = dir.resolve("back.kuml.kts")
            val result =
                KumlCli().test(
                    listOf("import", "--format", "xmi", "--xmi-dialect", "omg", xmi.absolutePath, "-o", out.absolutePath),
                )
            result.statusCode shouldBe 0
            result.output shouldNotContain "state machine script(s)"
            out.readText() shouldContain "stateDiagram(name = \"Order Lifecycle\")"
            dir.listFiles { f -> f.name.endsWith(".kuml.kts") }!!.map { it.name }.sorted() shouldBe
                listOf("back.kuml.kts", "order.kuml.kts")
            render(out)
        }

        test("a class and two state machines give three scripts that all render") {
            val dir = workDir()
            val input =
                dir.resolve("mixed.xmi").apply {
                    writeText(
                        omgDocument(
                            "<packagedElement xmi:type=\"uml:Class\" xmi:id=\"C\" name=\"C\"/>",
                            machineXml("m1", "Door"),
                            machineXml("m2", "Lamp"),
                        ),
                    )
                }
            val out = dir.resolve("mixed.kuml.kts")
            val result =
                KumlCli().test(
                    listOf("import", "--format", "xmi", "--xmi-dialect", "omg", input.absolutePath, "-o", out.absolutePath),
                )
            result.statusCode shouldBe 0
            result.output shouldContain "and 2 state machine script(s): mixed.Door.kuml.kts, mixed.Lamp.kuml.kts"
            out.readText() shouldContain "classOf"
            out.readText() shouldNotContain "stateDiagram"
            dir.resolve("mixed.Door.kuml.kts").readText() shouldContain "stateDiagram(name = \"Door\")"
            listOf(out, dir.resolve("mixed.Door.kuml.kts"), dir.resolve("mixed.Lamp.kuml.kts")).forEach { render(it) }
        }

        test("state machines only: the first one is the output file, the others go beside it") {
            val dir = workDir()
            val input = dir.resolve("only.xmi").apply { writeText(omgDocument(machineXml("m1", "Door"), machineXml("m2", "Lamp"))) }
            val out = dir.resolve("only.kuml.kts")
            KumlCli()
                .test(
                    listOf("import", "--format", "xmi", "--xmi-dialect", "omg", input.absolutePath, "-o", out.absolutePath),
                ).statusCode shouldBe
                0
            out.readText() shouldContain "stateDiagram(name = \"Door\")"
            dir.resolve("only.Lamp.kuml.kts").readText() shouldContain "stateDiagram(name = \"Lamp\")"
        }

        test("machine names with path characters, case twins and empty names stay in the output directory with unique names") {
            val dir = workDir()
            val sub = dir.resolve("out").apply { mkdirs() }
            val names = listOf("../x", "a/b", "A", "a", "", "..\\..\\y")
            val input =
                dir.resolve("names.xmi").apply {
                    writeText(
                        omgDocument(
                            "<packagedElement xmi:type=\"uml:Class\" xmi:id=\"C\" name=\"C\"/>",
                            *names.mapIndexed { i, n -> machineXml("m$i", n) }.toTypedArray(),
                        ),
                    )
                }
            val out = sub.resolve("names.kuml.kts")
            KumlCli()
                .test(
                    listOf("import", "--format", "xmi", "--xmi-dialect", "omg", input.absolutePath, "-o", out.absolutePath),
                ).statusCode shouldBe
                0
            val written = sub.list()!!.toList()
            written.size shouldBe 1 + names.size
            written.map { it.lowercase() }.toSet().size shouldBe written.size
            dir.list()!!.toSet() shouldBe setOf("names.xmi", "out")
            written.forEach { (it.contains('/') || it.contains('\\')) shouldBe false }
        }

        test("more state machines than the limit write nothing and fail with the I/O exit code") {
            val dir = workDir()
            val input =
                dir
                    .resolve(
                        "many.xmi",
                    ).apply { writeText(omgDocument(*(0..256).map { machineXml("m$it", "M$it") }.toTypedArray())) }
            val out = dir.resolve("many.kuml.kts")
            var status = -1
            val stderr =
                captureStderr {
                    status =
                        KumlCli()
                            .test(
                                listOf("import", "--format", "xmi", "--xmi-dialect", "omg", input.absolutePath, "-o", out.absolutePath),
                            ).statusCode
                }
            status shouldBe ExitCodes.IO_ERROR
            stderr shouldContain "state machines"
            dir.list()!!.toList() shouldBe listOf("many.xmi")
        }

        test("what the script cannot say about a state machine is counted as TODO on stderr") {
            val dir = workDir()
            val machine =
                "<packagedElement xmi:type=\"uml:StateMachine\" xmi:id=\"m\" name=\"m\"><region xmi:type=\"uml:Region\" xmi:id=\"m.r\">" +
                    "<subvertex xmi:type=\"uml:State\" xmi:id=\"s\" name=\"s\"><region xmi:type=\"uml:Region\" xmi:id=\"r1\" name=\"L\"><subvertex xmi:type=\"uml:State\" xmi:id=\"l\" name=\"l\"/></region>" +
                    "<region xmi:type=\"uml:Region\" xmi:id=\"r2\" name=\"R\"/></subvertex></region></packagedElement>"
            val input = dir.resolve("reg.xmi").apply { writeText(omgDocument(machine)) }
            var status = -1
            val stderr =
                captureStderr {
                    status = KumlCli().test(listOf("import", "--format", "xmi", "--xmi-dialect", "omg", input.absolutePath)).statusCode
                }
            status shouldBe 0
            stderr shouldContain "2 element(s) could not be printed"
        }

        test("many comments on state machine states import in linear time") {
            val dir = workDir()
            val n = 100_000
            val states =
                buildString {
                    for (i in 0 until n) {
                        append("<subvertex xmi:type=\"uml:State\" xmi:id=\"s$i\" name=\"S$i\">")
                        append("<ownedComment xmi:type=\"uml:Comment\" xmi:id=\"c$i\"><body>n</body></ownedComment></subvertex>")
                    }
                }
            val machine =
                "<packagedElement xmi:type=\"uml:StateMachine\" xmi:id=\"m1\" name=\"Big\">" +
                    "<region xmi:type=\"uml:Region\" xmi:id=\"m1.r\">$states</region></packagedElement>"
            val input =
                dir.resolve("big.xmi").apply {
                    writeText(omgDocument("<packagedElement xmi:type=\"uml:Class\" xmi:id=\"C\" name=\"C\"/>", machine))
                }
            val out = dir.resolve("big.kuml.kts")
            val started = System.nanoTime()
            KumlCli()
                .test(listOf("import", "--format", "xmi", "--xmi-dialect", "omg", input.absolutePath, "-o", out.absolutePath))
                .statusCode shouldBe 0
            ((System.nanoTime() - started) / 1_000_000_000L < 30L) shouldBe true
        }

        test("an existing extra script is reported, a symlink in its place is refused") {
            val dir = workDir()
            val input = dir.resolve("only.xmi").apply { writeText(omgDocument(machineXml("m1", "Door"), machineXml("m2", "Lamp"))) }
            val out = dir.resolve("only.kuml.kts")
            dir.resolve("only.Lamp.kuml.kts").writeText("old")
            val args = listOf("import", "--format", "xmi", "--xmi-dialect", "omg", input.absolutePath, "-o", out.absolutePath)
            var status = -1
            val stderr = captureStderr { status = KumlCli().test(args).statusCode }
            status shouldBe 0
            stderr shouldContain "overwriting existing file 'only.Lamp.kuml.kts'"

            val victim = dir.resolve("victim.txt").apply { writeText("keep") }
            val link = dir.resolve("only.Lamp.kuml.kts")
            link.delete()
            try {
                Files.createSymbolicLink(link.toPath(), victim.toPath())
            } catch (_: Exception) {
                return@test
            }
            var status2 = -1
            val stderr2 = captureStderr { status2 = KumlCli().test(args).statusCode }
            status2 shouldBe ExitCodes.IO_ERROR
            stderr2 shouldContain "symbolic link"
            victim.readText() shouldBe "keep"
        }
    })
