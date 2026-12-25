package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.bridge.bpmn.BpmnLayoutRefinement
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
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
    })
