package dev.kuml.transform.bpmnuml

import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluators
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0092: the script renderer writes partitions and edge weight as DSL and the script evaluates back. */
class UmlActivityScriptRendererPartitionTest :
    FunSpec({
        fun action(
            id: String,
            owner: String? = "act",
            partitions: List<String> = emptyList(),
            name: String = id,
        ) = UmlActivityNode(
            id = id,
            name = name,
            kind = UmlActivityNodeKind.ACTION,
            ownerActivityId = owner,
            partitionIds = partitions,
        )

        fun activity(
            vararg partitions: Pair<String, String>,
            name: String = "Act",
        ) = UmlActivity(id = "act", name = name, partitions = partitions.map { UmlActivityPartition(id = it.first, name = it.second) })

        fun evaluate(script: String): KumlDiagram {
            val result = ScriptEvaluators.forMode(ScriptEvaluators.MODE_IN_PROCESS).evaluate(source = script)
            check(result is EvaluatedScript.Success) { "script failed: $result\n$script" }
            return (result.diagram as ExtractedDiagram.Uml).diagram
        }

        fun KumlDiagram.membership(): Map<String, List<String>> {
            val names = elements.filterIsInstance<UmlActivity>().flatMap { it.partitions }.associate { it.id to it.name }
            return elements.filterIsInstance<UmlActivityNode>().associate { n -> n.name to n.partitionIds.map { names.getValue(it) } }
        }

        fun KumlDiagram.weights(): List<String?> = elements.filterIsInstance<UmlActivityEdge>().map { it.weight }

        test("partitions and weights are written as DSL and come back") {
            val model =
                UmlActivityModel(
                    name = "P",
                    nodes = listOf(action("a", partitions = listOf("p1")), action("b", partitions = listOf("p2")), action("c")),
                    edges =
                        listOf(
                            UmlActivityEdge(id = "e1", sourceId = "a", targetId = "b", weight = "3", guard = "x"),
                            UmlActivityEdge(id = "e2", sourceId = "b", targetId = "c", weight = "*"),
                            UmlActivityEdge(id = "e3", sourceId = "a", targetId = "c", weight = "007"),
                        ),
                    activities = listOf(activity("p1" to "Sales", "p2" to "Stock", "p3" to "Empty")),
                )
            val script = UmlActivityScriptRenderer.render(model)
            script shouldContain "partition(name = \"Sales\") {"
            script shouldContain "partition(name = \"Empty\") {"
            script shouldContain ", guard = \"x\", weight = 3)"
            script shouldContain ", weightAll = true)"
            script shouldNotContain "UML-009"
            val diagram = evaluate(script)
            diagram.membership() shouldBe mapOf("a" to listOf("Sales"), "b" to listOf("Stock"), "c" to emptyList())
            diagram.weights() shouldBe listOf("3", "*", "7")
        }

        test("a weight is also written without frames") {
            val model =
                UmlActivityModel(
                    name = "P",
                    nodes = listOf(action("a", owner = null), action("b", owner = null)),
                    edges = listOf(UmlActivityEdge(id = "e", sourceId = "a", targetId = "b", weight = "3")),
                )
            evaluate(UmlActivityScriptRenderer.render(model)).weights() shouldBe listOf("3")
        }

        test("an invalid weight becomes a comment and cannot leave it") {
            val model =
                UmlActivityModel(
                    name = "P",
                    nodes = listOf(action("a"), action("b")),
                    edges =
                        listOf(
                            UmlActivityEdge(id = "e", sourceId = "a", targetId = "b", weight = "1\nprintln(1)" + "x".repeat(1000)),
                        ),
                    activities = listOf(activity()),
                )
            val script = UmlActivityScriptRenderer.render(model)
            script shouldContain "is not valid (KUML-UML-E052) and is omitted"
            script.lines().none { it.trim().startsWith("println") } shouldBe true
            (script.length < 2000) shouldBe true
            evaluate(script).weights() shouldBe listOf(null)
        }

        test("a node in several partitions stays in the first one, the others are named") {
            val model =
                UmlActivityModel(
                    name = "P",
                    nodes = listOf(action("a", partitions = listOf("p1", "p2"))),
                    edges = emptyList(),
                    activities = listOf(activity("p1" to "Sales", "p2" to "Stock")),
                )
            val script = UmlActivityScriptRenderer.render(model)
            script shouldContain "// UML-0092: node 'a' is also in partition(s) 'Stock'"
            evaluate(script).membership() shouldBe mapOf("a" to listOf("Sales"))
        }

        test("more than 32 partitions are cut with a comment, the script still evaluates") {
            val model =
                UmlActivityModel(
                    name = "P",
                    nodes = listOf(action("a", partitions = listOf("p40"))),
                    edges = emptyList(),
                    activities = listOf(activity(*(1..40).map { "p$it" to "L$it" }.toTypedArray())),
                )
            val script = UmlActivityScriptRenderer.render(model)
            script shouldContain "// UML-0092: 8 further partition(s) omitted"
            script shouldContain "// UML-0092: partition membership of node 'a' not representable"
            evaluate(script).membership() shouldBe mapOf("a" to emptyList())
        }

        test("a free node with a partition is reported") {
            val model =
                UmlActivityModel(
                    name = "P",
                    nodes = listOf(action("a", owner = null, partitions = listOf("p1"))),
                    edges = emptyList(),
                )
            UmlActivityScriptRenderer.render(model) shouldContain "partition membership of node 'a' not representable"
        }

        test("hostile names are restored exactly and cannot inject code") {
            val hostile =
                listOf(
                    "\"",
                    "\$x",
                    "\${println(1)}",
                    "\\",
                    "a\nprintln(1)",
                    "a\rprintln(1)",
                    "\"\"\"",
                    "a println(1)",
                    "a println(1)",
                    "a\u0085println(1)",
                    "a\u0000b",
                    "a\tb",
                    "// x",
                    "\\u0041",
                )
            for (name in hostile) {
                val model =
                    UmlActivityModel(
                        name = name,
                        nodes = listOf(action("a", partitions = listOf("p1"), name = name)),
                        edges = emptyList(),
                        activities = listOf(activity("p1" to name, name = name)),
                    )
                val script = UmlActivityScriptRenderer.render(model)
                script.lines().none { it.trim().startsWith("println") } shouldBe true
                val diagram = evaluate(script)
                diagram.name shouldBe name
                val act = diagram.elements.filterIsInstance<UmlActivity>().single()
                act.name shouldBe name
                act.partitions.single().name shouldBe name
                diagram.elements
                    .filterIsInstance<UmlActivityNode>()
                    .single()
                    .name shouldBe name
            }
        }

        test("a model without partitions and weight has no UML-0092 comment") {
            val model =
                UmlActivityModel(
                    name = "P",
                    nodes = listOf(action("a"), action("b")),
                    edges = listOf(UmlActivityEdge(id = "e", sourceId = "a", targetId = "b")),
                    activities = listOf(activity()),
                )
            val script = UmlActivityScriptRenderer.render(model)
            script shouldNotContain "UML-0092"
            script shouldNotContain "partition("
        }
        // ── UML-0090: sub-partitions ────────────────────────────────────────────────────────

        fun nestedActivity(vararg partitions: Triple<String, String, String?>) =
            UmlActivity(
                id = "act",
                name = "Act",
                partitions = partitions.map { UmlActivityPartition(id = it.first, name = it.second, superPartitionId = it.third) },
            )

        test("sub-partitions are written as nested blocks, own nodes first, and evaluate back") {
            val model =
                UmlActivityModel(
                    name = "P",
                    nodes = listOf(action("a", partitions = listOf("s")), action("b", partitions = listOf("c"))),
                    edges = listOf(UmlActivityEdge(id = "e", sourceId = "a", targetId = "b")),
                    activities =
                        listOf(
                            nestedActivity(Triple("c", "Company", null), Triple("t", "Ship", null), Triple("s", "Sales", "c")),
                        ),
                )
            val script = UmlActivityScriptRenderer.render(model)
            val company = script.indexOf("partition(name = \"Company\") {")
            val own = script.indexOf("action(name = \"b\")")
            val sales = script.indexOf("partition(name = \"Sales\") {")
            val ship = script.indexOf("partition(name = \"Ship\") {")
            (company in 0 until own && own < sales && sales < ship) shouldBe true
            script shouldNotContain "UML-0090"
            val diagram = evaluate(script)
            diagram.membership() shouldBe mapOf("a" to listOf("Sales"), "b" to listOf("Company"))
            val partitions =
                diagram.elements
                    .filterIsInstance<UmlActivity>()
                    .single()
                    .partitions
            val byName = partitions.associateBy { it.name }
            byName.getValue("Sales").superPartitionId shouldBe byName.getValue("Company").id
        }

        test("an invalid hierarchy is written flat with a comment that cannot be left") {
            val model =
                UmlActivityModel(
                    name = "P",
                    nodes = listOf(action("a", partitions = listOf("p"))),
                    edges = emptyList(),
                    activities = listOf(nestedActivity(Triple("p", "bad\n\"name\"", "p"))),
                )
            val script = UmlActivityScriptRenderer.render(model)
            script shouldContain "// UML-0090: sub-partition 'bad \"name\"' not nested (invalid hierarchy)"
            val partitions =
                evaluate(script)
                    .elements
                    .filterIsInstance<UmlActivity>()
                    .single()
                    .partitions
            partitions.single().superPartitionId shouldBe null
        }

        test("UML-0090: flags are written as arguments, represents and edges as a safe comment") {
            val edges = (1..10).map { "e$it" }
            val partition =
                UmlActivityPartition(
                    id = "p1",
                    name = "Sales",
                    isDimension = true,
                    isExternal = true,
                    representsId = "C\nprintln(1)",
                    edgeIds = edges,
                )
            val model =
                UmlActivityModel(
                    name = "P",
                    nodes = listOf(action("a", partitions = listOf("p1"))),
                    edges = emptyList(),
                    activities = listOf(UmlActivity(id = "act", name = "Act", partitions = listOf(partition))),
                )
            val script = UmlActivityScriptRenderer.render(model)
            script shouldContain "partition(name = \"Sales\", isDimension = true, isExternal = true) {"
            script shouldContain
                "// UML-0090: represents C println(1) / edges e1, e2, e3, e4, e5, e6, e7, e8 (+2) not expressed"
            script shouldContain "// UML-0090: partition represents/edge are not expressed by the script"
            val back =
                evaluate(script)
                    .elements
                    .filterIsInstance<UmlActivity>()
                    .single()
                    .partitions
                    .single()
            back.isDimension shouldBe true
            back.isExternal shouldBe true
            back.representsId shouldBe null
        }
    })
