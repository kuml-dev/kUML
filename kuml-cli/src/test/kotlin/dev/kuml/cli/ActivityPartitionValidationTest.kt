package dev.kuml.cli

import dev.kuml.cli.validate.StructuralValidator
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe

/** UML-0082: `KUML-UML-E051`, `E052` and `W026` reach both validation paths of the CLI. */
class ActivityPartitionValidationTest :
    FunSpec({
        fun action(
            id: String,
            partitions: List<String> = emptyList(),
        ) = UmlActivityNode(id = id, name = id, kind = UmlActivityNodeKind.ACTION, partitionIds = partitions)

        val diagram =
            KumlDiagram(
                name = "d",
                type = DiagramType.ACTIVITY,
                elements =
                    listOf(
                        UmlActivity(
                            id = "A",
                            name = "A",
                            partitions =
                                listOf(
                                    UmlActivityPartition(id = "A.Used", name = "Used"),
                                    UmlActivityPartition(id = "A.Empty", name = "Empty"),
                                ),
                        ),
                        action("n1", listOf("A.Used")),
                        action("n2", listOf("A.Nowhere")),
                        action("n3"),
                        UmlActivityEdge(id = "e", sourceId = "n1", targetId = "n3", weight = "0"),
                    ),
            )

        test("the structural validator reports E051 and E052 as errors and W026 as a warning") {
            val v = StructuralValidator.validate(diagram)
            v.single { it.id == "KUML-UML-E051" }.severity shouldBe "error"
            v.single { it.id == "KUML-UML-E052" }.severity shouldBe "error"
            v.filter { it.id == "KUML-UML-W026" }.map { it.severity }.toSet() shouldBe setOf("warning")
            v.filter { it.id == "KUML-UML-W026" }.size shouldBe 2
        }

        test("the findings funnel of render and validate reports the same codes") {
            val codes = ValidationService.findingsOf(ExtractedDiagram.Uml(diagram)).map { it.code }
            codes shouldContain "KUML-UML-E051"
            codes shouldContain "KUML-UML-E052"
            codes shouldContain "KUML-UML-W026"
        }

        test("UML-0090: E051 for a nested dimension and W030 for an unknown represents reach validation") {
            val flagged =
                KumlDiagram(
                    name = "d",
                    type = DiagramType.ACTIVITY,
                    elements =
                        listOf(
                            UmlActivity(
                                id = "A",
                                name = "A",
                                partitions =
                                    listOf(
                                        UmlActivityPartition(id = "A.T", name = "T", representsId = "nothing"),
                                        UmlActivityPartition(id = "A.S", name = "S", superPartitionId = "A.T", isDimension = true),
                                    ),
                            ),
                            action("n", listOf("A.S")),
                        ),
                )
            val v = StructuralValidator.validate(flagged)
            v.single { it.id == "KUML-UML-E051" }.severity shouldBe "error"
            v.single { it.id == "KUML-UML-W030" }.severity shouldBe "warning"
        }
    })
