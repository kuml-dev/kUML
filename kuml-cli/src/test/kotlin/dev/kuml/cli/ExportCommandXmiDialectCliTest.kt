package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files

class ExportCommandXmiDialectCliTest :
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
                classOf("Foo") {
                    attribute("bar", "String")
                    attribute("odd", "Mystery")
                }
            }
            """.trimIndent()

        fun script(source: String = classScript): File =
            Files
                .createTempDirectory("kuml-xmi-dialect-")
                .toFile()
                .resolve("m.kuml.kts")
                .apply { writeText(source) }

        fun export(
            input: File,
            vararg options: String,
        ): Pair<com.github.ajalt.clikt.testing.CliktCommandTestResult, File> {
            val out = input.parentFile.resolve("o${System.nanoTime()}.xmi")
            val args = listOf("export") + options + listOf(input.absolutePath, "-o", out.absolutePath)
            return KumlCli().test(args) to out
        }

        /** The CLI writes warnings to the process stderr, which Clikt's test result does not capture. */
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

        test("--xmi-dialect omg writes the OMG namespace and warns about an unresolved type") {
            var written: Pair<Int, String>? = null
            val stderr =
                captureStderr {
                    val (result, out) = export(script(), "--format", "xmi", "--xmi-dialect", "omg")
                    written = result.statusCode to out.readText()
                }
            written!!.first shouldBe 0
            written.second shouldContain "http://www.omg.org/spec/UML/20161101"
            stderr shouldContain "warning: type 'Mystery'"
        }

        test("the eclipse dialect is byte-identical with and without the option") {
            if (!emfAvailable) return@test
            val input = script()
            val (_, plain) = export(input, "--format", "xmi")
            val (result, explicit) = export(input, "--format", "xmi", "--xmi-dialect", "eclipse")
            result.statusCode shouldBe 0
            explicit.readBytes().contentEquals(plain.readBytes()) shouldBe true
            plain.readText() shouldContain "eclipse.org/uml2/5.0.0"
        }

        test("--xmi-dialect omg writes templates, constraints and generalization sets") {
            val input =
                script(
                    """
                    classDiagram("Test") {
                        val animal = classOf("Animal")
                        val cat = classOf("Cat")
                        val link = generalization(specific = cat, general = animal)
                        classOf("Box") {
                            templateParameter(name = "T")
                            attribute("item", "T")
                            invariant(name = "ok", body = "true")
                        }
                        generalizationSet(name = "kind", isDisjoint = true) { include(generalization = link) }
                    }
                    """.trimIndent(),
                )
            val (result, out) = export(input, "--format", "xmi", "--xmi-dialect", "omg")
            result.statusCode shouldBe 0
            val xml = out.readText()
            xml shouldContain "uml:GeneralizationSet"
            xml shouldContain "uml:RedefinableTemplateSignature"
            xml shouldContain "uml:Constraint"
        }

        test("--xmi-dialect with another format is a usage error") {
            listOf("omg", "eclipse").forEach { dialect ->
                val (result, out) = export(script(), "--format", "arxml", "--xmi-dialect", dialect)
                result.statusCode shouldBe ExitCodes.USAGE
                out.exists() shouldBe false
            }
        }

        test("--xmi-ids is accepted with the omg dialect") {
            val (result, _) = export(script(), "--format", "xmi", "--xmi-dialect", "omg", "--xmi-ids")
            result.statusCode shouldBe 0
        }

        test("a diagram with nothing exportable is a script error and writes no file") {
            val input =
                script(
                    """
                    useCaseDiagram(name = "S") {
                        useCase(name = "Login")
                    }
                    """.trimIndent(),
                )
            var status = 0
            var exists = true
            val stderr =
                captureStderr {
                    val (result, out) = export(input, "--format", "xmi", "--xmi-dialect", "omg")
                    status = result.statusCode
                    exists = out.exists()
                }
            status shouldBe ExitCodes.SCRIPT_ERROR
            exists shouldBe false
            stderr shouldContain "nothing to write"
        }

        test("a C4 script is rejected like in the eclipse dialect") {
            val input =
                script(
                    """
                    c4Model(name = "c") {
                        val user = person(name = "User")
                        systemContextDiagram(name = "ctx") { include(user) }
                    }
                    """.trimIndent(),
                )
            var status = 0
            val stderr =
                captureStderr {
                    status = export(input, "--format", "xmi", "--xmi-dialect", "omg").first.statusCode
                }
            status shouldBe ExitCodes.SCRIPT_ERROR
            stderr shouldContain "supports UML models only"
        }

        test("a component with a port is exported without a left-out warning") {
            val input =
                script(
                    """
                    componentDiagram(name = "S") {
                        component("A") { port("p") }
                    }
                    """.trimIndent(),
                )
            var written = ""
            var status = -1
            val stderr =
                captureStderr {
                    val (result, out) = export(input, "--format", "xmi", "--xmi-dialect", "omg")
                    status = result.statusCode
                    written = out.readText()
                }
            status shouldBe 0
            written shouldContain "uml:Component"
            written shouldContain "uml:Port"
            stderr shouldNotContain "UmlComponent"
        }

        test("--xmi-dialect papyrus writes the Eclipse form that the EMF reader loads") {
            val input =
                script(
                    """
                    stateDiagram(name = "S") {
                        val start = initialState()
                        val open = state(name = "Open")
                        val closed = state(name = "Closed")
                        transition(source = start, target = open)
                        transition(source = open, target = closed) { guard = "paid" }
                    }
                    """.trimIndent(),
                )
            val out = input.parentFile.resolve("papyrus.uml")
            val result =
                KumlCli().test(listOf("export", "--format", "xmi", "--xmi-dialect", "papyrus", input.absolutePath, "-o", out.path))
            result.statusCode shouldBe 0
            val xml = out.readText()
            xml shouldContain "xmlns:uml=\"http://www.eclipse.org/uml2/5.0.0/UML\""
            xml shouldNotContain "20161101"
            xml shouldContain "<ownedRule xmi:type=\"uml:Constraint\""
            xml shouldContain "<guard xmi:idref="
            if (!emfAvailable) return@test
            val back = input.parentFile.resolve("back.kuml.kts")
            KumlCli().test(listOf("import", "--format", "xmi", out.absolutePath, "-o", back.path)).statusCode shouldBe 0
        }

        test("--xmi-dialect papyrus writes the other end of covered once and derives a *.uml name") {
            val input =
                script(
                    """
                    sequenceDiagram(name = "S") {
                        val a = lifeline(name = "a")
                        val b = lifeline(name = "b")
                        message(from = a, to = b, label = "ping()")
                    }
                    """.trimIndent(),
                )
            val result = KumlCli().test(listOf("export", "--format", "xmi", "--xmi-dialect", "papyrus", input.absolutePath))
            result.statusCode shouldBe 0
            val xml = input.parentFile.resolve("m.uml").readText()
            xml shouldContain "<covered xmi:idref="
            xml shouldNotContain "coveredBy"
        }

        test("the eclipse dialect writes to a *.uml file") {
            if (!emfAvailable) return@test
            val input = script()
            val out = input.parentFile.resolve("m.uml")
            KumlCli().test(listOf("export", "--format", "xmi", input.absolutePath, "-o", out.path)).statusCode shouldBe 0
            out.readText() shouldContain "eclipse.org/uml2/5.0.0"
        }

        test("help lists --xmi-dialect and the scope of the omg dialect") {
            val output = KumlCli().test(listOf("export", "--help")).output
            output shouldContain "--xmi-dialect"
            // The help text is wrapped by the terminal width.
            output.replace(Regex("\\s+"), " ") shouldContain "components, composite structures and deployments"
        }
    })
