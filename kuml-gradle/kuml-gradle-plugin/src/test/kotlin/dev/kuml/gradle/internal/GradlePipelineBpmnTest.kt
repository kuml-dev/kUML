package dev.kuml.gradle.internal

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.nio.file.Files
import kotlin.time.Duration.Companion.seconds

/** Wave L1c: the Gradle pipeline draws boundary events like the CLI does. */
class GradlePipelineBpmnTest :
    FunSpec({
        test("a boundary event inside an expanded sub-process is drawn, a hidden one is not").config(timeout = 90.seconds) {
            val file =
                Files.createTempFile("bpmn", ".kuml.kts").toFile().apply {
                    deleteOnExit()
                    writeText(
                        """
                        |import dev.kuml.bpmn.dsl.*
                        |import dev.kuml.bpmn.model.*
                        |
                        |bpmnModel(name = "M") {
                        |    process(id = "p", name = "P") {
                        |        subProcess(name = "Outer", expanded = true) {
                        |            val work = task(name = "Work")
                        |            sequenceFlow(from = boundaryEvent(attachedTo = work, name = "ShownTimer"), to = work)
                        |        }
                        |        val other = task(name = "Other")
                        |        sequenceFlow(from = boundaryEvent(attachedTo = other, name = "HiddenTimer"), to = other)
                        |    }
                        |    diagram(name = "D", processId = "p") { include("p_sub_1", "p_sub_1_task_1", "p_sub_1_boundary_2", "p_task_2") }
                        |}
                        """.trimMargin(),
                    )
                }
            val extracted = GradlePipeline.evaluate(file)
            val svg = GradlePipeline.renderSvg(extracted = extracted, theme = GradlePipeline.defaultTheme())
            svg shouldContain "ShownTimer"
            svg shouldNotContain "HiddenTimer"
            GradlePipeline.renderPng(extracted = extracted, theme = GradlePipeline.defaultTheme(), widthPx = 600).size shouldBeGreaterThan
                100
        }
    })
