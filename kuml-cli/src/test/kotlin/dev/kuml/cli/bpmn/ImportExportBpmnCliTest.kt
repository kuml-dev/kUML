package dev.kuml.cli.bpmn

import com.github.ajalt.clikt.testing.test
import dev.kuml.cli.ExitCodes
import dev.kuml.cli.KumlCli
import dev.kuml.io.bpmn.BpmnXml
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.nio.file.Files

class ImportExportBpmnCliTest :
    FunSpec({
        fun workDir(): File = Files.createTempDirectory("kuml-bpmn-cli-").toFile()

        fun fixture(dir: File): File =
            dir.resolve("order.bpmn").apply {
                writeText(
                    checkNotNull(ImportExportBpmnCliTest::class.java.getResource("/bpmn/order-with-lanes.bpmn")).readText(),
                )
            }

        /** Exit code and what the command wrote to System.err. */
        fun cli(vararg args: String): Pair<Int, String> {
            val original = System.err
            val buffer = ByteArrayOutputStream()
            System.setErr(PrintStream(buffer, true, Charsets.UTF_8))
            val result =
                try {
                    KumlCli().test(args.toList())
                } finally {
                    System.setErr(original)
                }
            return result.statusCode to buffer.toString(Charsets.UTF_8) + result.stderr
        }

        fun model(file: File) = BpmnXml.import(file.readText())

        test("file to script, validate, render, export and import again give the same model") {
            val dir = workDir()
            val source = fixture(dir)
            val script = dir.resolve("order.kuml.kts")
            val (importCode, importErr) = cli("import", "--format", "bpmn", source.path)
            importCode shouldBe 0
            importErr shouldContain "warning: diagram interchange"
            importErr shouldContain "'extensionElements'"
            importErr shouldContain "note: the script holds 3 diagrams"
            importErr shouldNotContain "overwriting"

            cli("validate", script.path).first shouldBe 0
            val svg = dir.resolve("order.svg")
            cli("render", script.path, "--format", "svg", "-o", svg.path).first shouldBe 0
            val drawn = svg.readText()
            listOf("Web Shop", "Sales", "Finance", "Check order", "Charge card").forEach { drawn shouldContain it }

            val exported = dir.resolve("again.bpmn")
            val (exportCode, exportErr) = cli("export", "--format", "bpmn", script.path, "-o", exported.path)
            exportCode shouldBe 0
            exportErr shouldContain "warning: diagram views are not written"
            model(exported) shouldBe model(source)

            val second = dir.resolve("second.kuml.kts")
            cli("import", "--format", "bpmn", exported.path, "-o", second.path).first shouldBe 0
            second.readText() shouldBe script.readText()
        }

        test("default output names and the overwrite warning") {
            val dir = workDir()
            val source = fixture(dir)
            cli("import", "--format", "bpmn", source.path).first shouldBe 0
            cli("import", "--format", "bpmn", source.path).second shouldContain "overwriting existing file 'order.kuml.kts'"
            val (code, err) = cli("export", "--format", "bpmn", dir.resolve("order.kuml.kts").path)
            code shouldBe 0
            err shouldContain "overwriting existing file 'order.bpmn'"
        }

        test("a DSL script survives export, import and render") {
            val dir = workDir()
            val script =
                dir.resolve("m.kuml.kts").apply {
                    writeText(
                        """
                        bpmnModel(name = "Shop") {
                            process(id = "p") {
                                val s = startEvent(name = "Start")
                                val t = task(name = "Pack parcel")
                                val e = endEvent(name = "End")
                                sequenceFlow(s, t)
                                sequenceFlow(t, e)
                            }
                            diagram(name = "Shop", processId = "p")
                        }
                        """.trimIndent(),
                    )
                }
            val xml = dir.resolve("m.bpmn")
            cli("export", "--format", "bpmn", script.path).first shouldBe 0
            val back = dir.resolve("back.kuml.kts")
            cli("import", "--format", "bpmn", xml.path, "-o", back.path).first shouldBe 0
            val svg = dir.resolve("back.svg")
            cli("render", back.path, "--format", "svg", "-o", svg.path).first shouldBe 0
            svg.readText() shouldContain "Pack parcel"
        }

        test("another model kind and a pure choreography exit 3, XMI options exit 2") {
            val dir = workDir()
            val uml = dir.resolve("u.kuml.kts").apply { writeText("classDiagram(\"D\") { classOf(\"A\") }") }
            val (code, err) = cli("export", "--format", "bpmn", uml.path)
            code shouldBe ExitCodes.SCRIPT_ERROR
            err shouldContain "supports BPMN models only"
            dir.resolve("u.bpmn").exists() shouldBe false

            val choreography =
                dir.resolve("c.kuml.kts").apply {
                    writeText(
                        """
                        import dev.kuml.bpmn.model.BpmnChoreography
                        import dev.kuml.bpmn.model.BpmnModel
                        import dev.kuml.bpmn.model.ChoreographyDiagram

                        BpmnModel(
                            name = "C",
                            choreographies = listOf(BpmnChoreography(id = "ch")),
                            diagrams = listOf(ChoreographyDiagram(name = "C", choreographyId = "ch")),
                        )
                        """.trimIndent(),
                    )
                }
            cli("export", "--format", "bpmn", choreography.path).first shouldBe ExitCodes.SCRIPT_ERROR
            dir.resolve("c.bpmn").exists() shouldBe false

            cli("export", "--format", "bpmn", "--xmi-ids", uml.path).first shouldBe ExitCodes.USAGE
            cli("import", "--format", "bpmn", "--xmi-dialect", "omg", uml.path).first shouldBe ExitCodes.USAGE
        }

        test("broken, hostile and empty documents exit 4 and write nothing") {
            val ns = "http://www.omg.org/spec/BPMN/20100524/MODEL"
            listOf(
                "<definitions",
                "<!DOCTYPE d [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><definitions xmlns=\"$ns\">&e;</definitions>",
                "<definitions xmlns=\"$ns\"/>",
                "<html/>",
            ).forEach { content ->
                val dir = workDir()
                val source = dir.resolve("x.bpmn").apply { writeText(content) }
                val (code, err) = cli("import", "--format", "bpmn", source.path)
                code shouldBe ExitCodes.IO_ERROR
                err shouldContain "BPMN import error"
                err shouldNotContain "[Fatal Error]"
                dir.resolve("x.kuml.kts").exists() shouldBe false
            }
        }

        test("text from the document never becomes code") {
            val dir = workDir()
            val marker = dir.resolve("marker")
            val payload = "\"); java.io.File(\"${marker.path}\").writeText(\"x\") //"
            val hostile = "$payload \${java.io.File(\"${marker.path}\").createNewFile()} \$x \"\"\" \\ */ \u2028 \u202e"

            fun attribute(value: String) =
                value
                    .replace("&", "&amp;")
                    .replace("\"", "&quot;")
                    .replace("<", "&lt;")
            val xml =
                """<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL" name="${attribute(hostile)}">
                     <process id="${attribute(payload)}" name="${attribute(hostile)}">
                       <task id="a" name="${attribute(hostile)}"/>
                       <sequenceFlow id="f" sourceRef="a" targetRef="a">
                         <conditionExpression>${attribute(hostile)}</conditionExpression></sequenceFlow>
                       <textAnnotation id="n"><text>${attribute(hostile)}</text></textAnnotation>
                     </process></definitions>"""
            val source = dir.resolve("h.bpmn").apply { writeText(xml) }
            cli("import", "--format", "bpmn", source.path).first shouldBe 0
            val out = dir.resolve("out.bpmn")
            cli("export", "--format", "bpmn", dir.resolve("h.kuml.kts").path, "-o", out.path).first shouldBe 0
            marker.exists() shouldBe false
            model(out) shouldBe model(source)
            model(out)
                .processes
                .single()
                .textAnnotations
                .single()
                .note.body shouldBe hostile
        }
    })
