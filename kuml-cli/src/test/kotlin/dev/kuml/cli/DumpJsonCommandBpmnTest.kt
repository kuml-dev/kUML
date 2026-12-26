package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.bridge.bpmn.BpmnLayoutRefinement
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json
import java.nio.file.Files

/** Wave L1b: `dump-json` writes the refined BPMN layout, the same one the renderers draw. */
class DumpJsonCommandBpmnTest :
    FunSpec({
        test("the dumped process layout is inside the canvas, carries the event labels and is already refined") {
            val script = Files.createTempFile("kuml-dump-json-bpmn", ".kuml.kts").toFile()
            script.writeText(
                """
                |import dev.kuml.bpmn.dsl.*
                |import dev.kuml.bpmn.model.*
                |
                |bpmnModel(name = "M") {
                |    process(id = "p", name = "P") {
                |        val start = startEvent(name = "A long name of the start event")
                |        val work = task(name = "Work")
                |        val done = endEvent(name = "Done")
                |        sequenceFlow(from = start, to = work)
                |        sequenceFlow(from = work, to = done)
                |    }
                |    diagram(name = "D", processId = "p")
                |}
                """.trimMargin(),
            )
            val out = Files.createTempDirectory("kuml-dump-json-bpmn").toFile()
            val layoutOut = out.resolve("layout.json")
            val modelOut = out.resolve("model.json")

            KumlCli().test(
                listOf(
                    "dump-json",
                    script.absolutePath,
                    "--diagram-out",
                    out.resolve("diagram.json").absolutePath,
                    "--layout-out",
                    layoutOut.absolutePath,
                    "--model-out",
                    modelOut.absolutePath,
                ),
            )

            val json =
                Json {
                    ignoreUnknownKeys = true
                    classDiscriminator = "@type"
                }
            val layout = json.decodeFromString(LayoutResult.serializer(), layoutOut.readText())
            val labels = layout.nodes.values.mapNotNull { it.labels[BpmnLayoutRefinement.NODE_LABEL_KEY] }
            labels.size shouldBe 2
            for (rect in layout.nodes.values.map { it.bounds } + labels) {
                rect.origin.x shouldBeGreaterThanOrEqual 0f
                rect.origin.y shouldBeGreaterThanOrEqual 0f
                (rect.origin.x + rect.size.width) shouldBeLessThanOrEqual layout.canvas.width
                (rect.origin.y + rect.size.height) shouldBeLessThanOrEqual layout.canvas.height
            }
            val process = json.decodeFromString(BpmnModel.serializer(), modelOut.readText()).processes.single()
            BpmnLayoutRefinement.refineProcess(elements = process.renderableElements(), layout = layout) shouldBe layout
        }

        test("a hidden boundary event and its self edge are missing, also after a second pass") {
            val script = Files.createTempFile("kuml-dump-json-bpmn-hidden", ".kuml.kts").toFile()
            script.writeText(
                """
                |import dev.kuml.bpmn.dsl.*
                |import dev.kuml.bpmn.model.*
                |
                |bpmnModel(name = "M") {
                |    process(id = "p", name = "P") {
                |        val work = task(name = "Work")
                |        sequenceFlow(from = boundaryEvent(attachedTo = work, name = "Hidden"), to = work)
                |    }
                |    diagram(name = "D", processId = "p") { include("p_task_1") }
                |}
                """.trimMargin(),
            )
            val out = Files.createTempDirectory("kuml-dump-json-bpmn").toFile()
            val layoutOut = out.resolve("layout.json")
            val modelOut = out.resolve("model.json")
            KumlCli().test(
                listOf(
                    "dump-json",
                    script.absolutePath,
                    "--diagram-out",
                    out.resolve("diagram.json").absolutePath,
                    "--layout-out",
                    layoutOut.absolutePath,
                    "--model-out",
                    modelOut.absolutePath,
                ),
            )
            val json =
                Json {
                    ignoreUnknownKeys = true
                    classDiscriminator = "@type"
                }
            val layout = json.decodeFromString(LayoutResult.serializer(), layoutOut.readText())
            layout.nodes.keys.map { it.value } shouldBe listOf("p_task_1")
            layout.edges.size shouldBe 0
        }

        test("what the diagram cannot show is warned about on stderr for SVG and not for LaTeX") {
            val script = Files.createTempFile("kuml-render-bpmn-warning", ".kuml.kts").toFile()
            script.writeText(
                """
                |import dev.kuml.bpmn.dsl.*
                |import dev.kuml.bpmn.model.*
                |
                |bpmnModel(name = "M") {
                |    process(id = "p", name = "P") {
                |        val work = task(name = "Work")
                |        dataAssociation(from = "ghost", to = work)
                |    }
                |    diagram(name = "D", processId = "p")
                |}
                """.trimMargin(),
            )
            val out = Files.createTempDirectory("kuml-render-bpmn-warning").toFile()

            fun stderrOf(format: String): String {
                val captured = java.io.ByteArrayOutputStream()
                val original = System.err
                System.setErr(java.io.PrintStream(captured, true, "UTF-8"))
                try {
                    KumlCli().test(
                        listOf("render", script.absolutePath, "-f", format, "-o", out.resolve("d.$format").absolutePath),
                    )
                } finally {
                    System.setErr(original)
                }
                return captured.toString("UTF-8")
            }
            stderrOf("svg") shouldContain "is not drawn"
            stderrOf("latex") shouldNotContain "is not drawn"
        }
    })
