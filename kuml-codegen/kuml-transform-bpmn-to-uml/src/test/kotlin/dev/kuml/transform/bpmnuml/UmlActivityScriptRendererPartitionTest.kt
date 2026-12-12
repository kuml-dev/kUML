package dev.kuml.transform.bpmnuml

import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0082 / UML-0091: the script cannot carry partitions and weight; it says so in a comment, nothing else changes. */
class UmlActivityScriptRendererPartitionTest :
    FunSpec({
        fun action(
            id: String,
            owner: String? = null,
            partitions: List<String> = emptyList(),
        ) = UmlActivityNode(id = id, name = id, kind = UmlActivityNodeKind.ACTION, ownerActivityId = owner, partitionIds = partitions)

        test("a partition and a weight are written as comments") {
            val model =
                UmlActivityModel(
                    name = "P",
                    nodes = listOf(action("a", "act", listOf("act.Lane")), action("b", "act")),
                    edges = listOf(UmlActivityEdge(id = "e", sourceId = "a", targetId = "b", weight = "3")),
                    activities =
                        listOf(
                            UmlActivity(
                                id = "act",
                                name = "Act",
                                partitions = listOf(UmlActivityPartition(id = "act.Lane", name = "Lane")),
                            ),
                        ),
                )
            val script = UmlActivityScriptRenderer.render(model)
            script shouldContain "// UML-0091: partition 'Lane' omitted (1 node(s))"
            script shouldContain "// UML-0091: weight 3 omitted"
        }

        test("a model without partitions and weight is rendered without any UML-0091 comment") {
            val model =
                UmlActivityModel(
                    name = "P",
                    nodes = listOf(action("a", "act"), action("b", "act")),
                    edges = listOf(UmlActivityEdge(id = "e", sourceId = "a", targetId = "b")),
                    activities = listOf(UmlActivity(id = "act", name = "Act")),
                )
            UmlActivityScriptRenderer.render(model) shouldNotContain "UML-0091"
        }

        test("a hostile weight and a line break in a partition name cannot leave the comment") {
            val model =
                UmlActivityModel(
                    name = "P",
                    nodes = listOf(action("a", "act")),
                    edges = listOf(UmlActivityEdge(id = "e", sourceId = "a", targetId = "a", weight = "1\nprintln(1)" + "x".repeat(1000))),
                    activities =
                        listOf(
                            UmlActivity(
                                id = "act",
                                name = "Act",
                                partitions = listOf(UmlActivityPartition(id = "p", name = "L\nprintln(2)")),
                            ),
                        ),
                )
            val script = UmlActivityScriptRenderer.render(model)
            script.lines().none { it.trim().startsWith("println") } shouldBe true
            (script.length < 2000) shouldBe true
        }
    })
