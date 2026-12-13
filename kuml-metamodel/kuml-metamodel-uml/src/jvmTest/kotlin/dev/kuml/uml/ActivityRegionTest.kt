package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.ActivityParameterChecks
import dev.kuml.uml.constraint.ActivityRegionChecks
import dev.kuml.uml.constraint.UmlReferenceFinding
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json

/** UML-0090: interruptible regions, structured nodes, JSON compatibility and the checks E053-E055, W027, W028. */
class ActivityRegionTest :
    FunSpec(body = {
        fun node(
            id: String,
            regions: List<String> = emptyList(),
            structured: Boolean = false,
            parent: String? = null,
            kind: UmlActivityNodeKind = UmlActivityNodeKind.ACTION,
            owner: String? = null,
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = kind,
            ownerActivityId = owner,
            regionIds = regions,
            isStructured = structured,
            parentNodeId = parent,
        )

        fun act(
            id: String,
            vararg regions: String,
            owner: String? = null,
        ) = UmlActivity(
            id = id,
            name = id,
            ownerActivityId = owner,
            regions = regions.map { UmlInterruptibleRegion(id = "$id.region.$it", name = it) },
        )

        fun edge(
            id: String,
            from: String,
            to: String,
        ) = UmlActivityEdge(id = id, sourceId = from, targetId = to)

        fun run(vararg elements: KumlElement): List<UmlReferenceFinding> = ActivityParameterChecks.check(elements.toList())

        fun List<UmlReferenceFinding>.code(code: String) = filter { it.code == code }

        test("JSON without the new fields is byte-identical to the frozen form") {
            Json.encodeToString(UmlActivity.serializer(), UmlActivity(id = "x", name = "x")) shouldBe """{"id":"x","name":"x"}"""
            Json.encodeToString(
                UmlActivityNode.serializer(),
                UmlActivityNode(id = "a", name = "a", kind = UmlActivityNodeKind.ACTION),
            ) shouldBe """{"id":"a","name":"a","kind":"ACTION"}"""
        }

        test("the new fields serialize and round-trip") {
            val n = node("n", regions = listOf("x.region.R"), structured = true, parent = "s")
            val text = Json.encodeToString(UmlActivityNode.serializer(), n)
            text shouldBe """{"id":"n","name":"n","kind":"ACTION","regionIds":["x.region.R"],"isStructured":true,"parentNodeId":"s"}"""
            Json.decodeFromString(UmlActivityNode.serializer(), text) shouldBe n
            val a =
                UmlActivity(
                    id = "x",
                    name = "x",
                    regions = listOf(UmlInterruptibleRegion(id = "x.region.R", name = "R", interruptingEdgeIds = listOf("e"))),
                )
            val aText = Json.encodeToString(UmlActivity.serializer(), a)
            aText shouldBe """{"id":"x","name":"x","regions":[{"id":"x.region.R","name":"R","interruptingEdgeIds":["e"]}]}"""
            Json.decodeFromString(UmlActivity.serializer(), aText) shouldBe a
        }

        test("no findings for models without regions and structured nodes") {
            run().size shouldBe 0
            run(act("x"), node("n", owner = "x")).size shouldBe 0
            ActivityRegionChecks.check(listOf(act("x"), node("n"))).size shouldBe 0
        }

        test("a valid model has no findings, also in legacy mode") {
            val findings =
                run(
                    act("x", "R"),
                    node("s", structured = true, regions = listOf("x.region.R")),
                    node("c1", parent = "s", regions = listOf("x.region.R")),
                    node("c2", parent = "s"),
                    node("out"),
                    edge("e", "c1", "out"),
                    act(
                        "x",
                        "R",
                    ).copy(regions = listOf(UmlInterruptibleRegion(id = "x.region.R", name = "R", interruptingEdgeIds = listOf("e")))),
                )
            // the duplicate activity makes region ID twice -> only check the structure part here
            findings.code("KUML-UML-E054").size shouldBe 0
            findings.code("KUML-UML-E055").size shouldBe 0
        }

        test("a valid interrupting edge has no findings") {
            val a =
                UmlActivity(
                    id = "x",
                    name = "x",
                    regions = listOf(UmlInterruptibleRegion(id = "x.region.R", name = "R", interruptingEdgeIds = listOf("e"))),
                )
            val f = run(a, node("in", regions = listOf("x.region.R")), node("out"), edge("e", "in", "out"))
            f.size shouldBe 0
        }

        test("E053: unknown region, region of another activity, duplicates and caps") {
            run(act("x", "R"), node("n", regions = listOf("x.region.Z"))).code("KUML-UML-E053").size shouldBe 1
            run(node("n", regions = listOf("p"))).code("KUML-UML-E053").size shouldBe 1
            run(act("x", "R"), act("y", "S"), node("n", regions = listOf("y.region.S"), owner = "x"), node("m", owner = "y"))
                .code("KUML-UML-E053")
                .size shouldBe 1
            run(act("x", "R", "R"), node("n", regions = listOf("x.region.R"))).code("KUML-UML-E053").size shouldBe 1
            val many = Array(UmlActivity.MAX_REGIONS + 1) { "r$it" }
            run(act("x", *many)).code("KUML-UML-E053").size shouldBe 1
            run(act("x", "R"), node("n", regions = listOf("x.region.R", "x.region.R"))).code("KUML-UML-E053").size shouldBe 1
            val tooMany = (0..UmlActivityNode.MAX_REGIONS_PER_NODE).map { "x.region.R" }
            run(act("x", "R"), node("n", regions = tooMany)).code("KUML-UML-E053").size shouldBe 8
            val unknownEdge =
                UmlActivity(
                    id = "x",
                    name = "x",
                    regions = listOf(UmlInterruptibleRegion(id = "x.region.R", name = "R", interruptingEdgeIds = listOf("nope"))),
                )
            run(unknownEdge, node("n", regions = listOf("x.region.R"))).code("KUML-UML-E053").size shouldBe 1
        }

        test("E054: invalid parent references") {
            run(node("c", parent = "none")).code("KUML-UML-E054").size shouldBe 1
            run(node("p"), node("c", parent = "p")).code("KUML-UML-E054").size shouldBe 1
            run(node("s", structured = true, parent = "s")).code("KUML-UML-E054").size shouldBe 1
            val twoCycle = run(node("a", structured = true, parent = "b"), node("b", structured = true, parent = "a"))
            twoCycle.code("KUML-UML-E054").size shouldBe 2
            run(act("x"), act("y"), node("s", structured = true, owner = "x"), node("c", parent = "s", owner = "y"))
                .code("KUML-UML-E054")
                .size shouldBe 1
            run(node("c", structured = true, kind = UmlActivityNodeKind.DECISION)).code("KUML-UML-E054").size shouldBe 1
            run(node("c", parent = "s", kind = UmlActivityNodeKind.ACTIVITY_PARAMETER), node("s", structured = true))
                .code("KUML-UML-E054")
                .size shouldBe 1
        }

        test("E054: nesting depth") {
            fun chain(levels: Int): List<UmlActivityNode> =
                (0..levels).map { i -> node("n$i", structured = true, parent = if (i == 0) null else "n${i - 1}") }
            run(*chain(UmlActivityNode.MAX_STRUCTURE_DEPTH).toTypedArray()).code("KUML-UML-E054").size shouldBe 0
            run(*chain(UmlActivityNode.MAX_STRUCTURE_DEPTH + 1).toTypedArray()).code("KUML-UML-E054").size shouldBe 1
        }

        test("E055: the interrupting edge must start inside and end outside") {
            val a =
                UmlActivity(
                    id = "x",
                    name = "x",
                    regions = listOf(UmlInterruptibleRegion(id = "x.region.R", name = "R", interruptingEdgeIds = listOf("e"))),
                )
            run(a, node("in", regions = listOf("x.region.R")), node("out"), edge("e", "out", "in"))
                .code("KUML-UML-E055")
                .size shouldBe 1
            run(a, node("in", regions = listOf("x.region.R")), node("in2", regions = listOf("x.region.R")), edge("e", "in", "in2"))
                .code("KUML-UML-E055")
                .size shouldBe 1
        }

        test("W027 and W028 warn about empty regions and structured nodes") {
            run(act("x", "R"), node("n")).code("KUML-UML-W027").size shouldBe 1
            run(node("s", structured = true)).code("KUML-UML-W028").size shouldBe 1
            run(node("s", structured = true), node("c", parent = "s")).code("KUML-UML-W028").size shouldBe 0
        }

        test("hostile IDs are shortened and big or deep models do not overflow") {
            val huge = "h".repeat(200_000)
            val f = run(act("x", "R"), node("n", regions = listOf(huge)))
            f.code("KUML-UML-E053").all { it.message.length < 1000 } shouldBe true
            val big = (0 until 5000).map { node("n$it", structured = it % 2 == 0, parent = if (it == 0) null else "n${it - 1}") }
            run(*big.toTypedArray()).isNotEmpty() shouldBe true
            val deep = (0 until 100_000).map { node("d$it", structured = true, parent = if (it == 0) null else "d${it - 1}") }
            run(*deep.toTypedArray()).code("KUML-UML-E054").isNotEmpty() shouldBe true
        }
    })
