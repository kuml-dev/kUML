package dev.kuml.cli

import dev.kuml.cli.validate.StructuralValidator
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlInterruptibleRegion
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe

/** UML-0090: `KUML-UML-E053`, `E054`, `E055`, `W027` and `W028` reach both validation paths of the CLI. */
class ActivityRegionValidationTest :
    FunSpec({
        fun action(
            id: String,
            regions: List<String> = emptyList(),
            structured: Boolean = false,
            parent: String? = null,
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = UmlActivityNodeKind.ACTION,
            regionIds = regions,
            isStructured = structured,
            parentNodeId = parent,
        )

        val diagram =
            KumlDiagram(
                name = "d",
                type = DiagramType.ACTIVITY,
                elements =
                    listOf(
                        UmlActivity(
                            id = "A",
                            name = "A",
                            regions =
                                listOf(
                                    UmlInterruptibleRegion(id = "A.region.R", name = "R", interruptingEdgeIds = listOf("e")),
                                    UmlInterruptibleRegion(id = "A.region.Empty", name = "Empty"),
                                ),
                        ),
                        action("in", regions = listOf("A.region.R", "A.region.Nowhere")),
                        action("other"),
                        action("s", structured = true),
                        action("c", parent = "ghost"),
                        // interrupting edge ends inside the region -> E055
                        UmlActivityEdge(id = "e", sourceId = "other", targetId = "in"),
                    ),
            )

        test("the structural validator reports E053, E054, E055 as errors and W027, W028 as warnings") {
            val v = StructuralValidator.validate(diagram)
            v.single { it.id == "KUML-UML-E053" }.severity shouldBe "error"
            v.single { it.id == "KUML-UML-E054" }.severity shouldBe "error"
            v.single { it.id == "KUML-UML-E055" }.severity shouldBe "error"
            v.single { it.id == "KUML-UML-W027" }.severity shouldBe "warning"
            v.single { it.id == "KUML-UML-W028" }.severity shouldBe "warning"
        }

        test("the findings funnel of render and validate reports the same codes") {
            val codes = ValidationService.findingsOf(ExtractedDiagram.Uml(diagram)).map { it.code }
            listOf("KUML-UML-E053", "KUML-UML-E054", "KUML-UML-E055", "KUML-UML-W027", "KUML-UML-W028").forEach { codes shouldContain it }
        }
    })
