package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.ActivityParameterChecks
import dev.kuml.uml.constraint.ActivityPartitionChecks
import dev.kuml.uml.constraint.UmlReferenceFinding
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json

/** UML-0082: activity partitions, edge weight, JSON compatibility and the checks E051, E052 and W026. */
class ActivityPartitionTest :
    FunSpec(body = {
        fun node(
            id: String,
            partitions: List<String> = emptyList(),
            owner: String? = null,
            kind: UmlActivityNodeKind = UmlActivityNodeKind.ACTION,
        ) = UmlActivityNode(id = id, name = id, kind = kind, ownerActivityId = owner, partitionIds = partitions)

        fun act(
            id: String,
            vararg partitions: String,
            owner: String? = null,
        ) = UmlActivity(
            id = id,
            name = id,
            ownerActivityId = owner,
            partitions = partitions.map { UmlActivityPartition(id = "$id.$it", name = it) },
        )

        fun edge(
            id: String,
            weight: String?,
        ) = UmlActivityEdge(id = id, sourceId = "a", targetId = "b", weight = weight)

        fun run(vararg elements: KumlElement): List<UmlReferenceFinding> = ActivityParameterChecks.check(elements.toList())

        fun List<UmlReferenceFinding>.code(code: String) = filter { it.code == code }

        test("JSON without the new fields is byte-identical to the frozen form") {
            Json.encodeToString(UmlActivity.serializer(), UmlActivity(id = "x", name = "x")) shouldBe """{"id":"x","name":"x"}"""
            Json.encodeToString(
                UmlActivityNode.serializer(),
                UmlActivityNode(id = "a", name = "a", kind = UmlActivityNodeKind.ACTION),
            ) shouldBe """{"id":"a","name":"a","kind":"ACTION"}"""
            Json.encodeToString(
                UmlActivityEdge.serializer(),
                UmlActivityEdge(id = "e", sourceId = "a", targetId = "b"),
            ) shouldBe """{"id":"e","sourceId":"a","targetId":"b"}"""
        }

        test("the new fields serialize and round-trip") {
            val a = act("x", "Kunde")
            Json.decodeFromString(UmlActivity.serializer(), Json.encodeToString(UmlActivity.serializer(), a)) shouldBe a
            val n = node("n", listOf("x.Kunde"))
            val nText = Json.encodeToString(UmlActivityNode.serializer(), n)
            nText shouldBe """{"id":"n","name":"n","kind":"ACTION","partitionIds":["x.Kunde"]}"""
            Json.decodeFromString(UmlActivityNode.serializer(), nText) shouldBe n
            val e = edge("e", "*")
            val eText = Json.encodeToString(UmlActivityEdge.serializer(), e)
            eText shouldBe """{"id":"e","sourceId":"a","targetId":"b","weight":"*"}"""
            Json.decodeFromString(UmlActivityEdge.serializer(), eText) shouldBe e
        }

        test("no findings without partitions and without weight") {
            run().size shouldBe 0
            run(act("x"), node("n", owner = "x")).size shouldBe 0
            ActivityPartitionChecks.check(listOf(act("x"), node("n"))).size shouldBe 0
        }

        test("a valid model has no findings, also in legacy mode") {
            val findings = run(act("x", "A", "B"), node("n1", listOf("x.A")), node("n2", listOf("x.A", "x.B")), node("n3", listOf("x.B")))
            findings.size shouldBe 0
        }

        test("E051 (a): unknown partition, also without any activity") {
            run(act("x", "A"), node("n", listOf("x.A")), node("m", listOf("x.Z"))).code("KUML-UML-E051").map { it.subjectId } shouldBe
                listOf("m")
            run(node("n", listOf("p"))).code("KUML-UML-E051").size shouldBe 1
        }

        test("E051 (b): partition of another activity in grouped mode") {
            val findings =
                run(
                    act("x", "A"),
                    act("y", "B"),
                    node("n", listOf("y.B"), owner = "x"),
                    node("m", listOf("y.B"), owner = "y"),
                ).code("KUML-UML-E051")
            findings.map { it.subjectId } shouldBe listOf("n")
        }

        test("E051 (b): a parameter node takes the owner from its parameter") {
            val param = UmlParameter(id = "x.p", name = "p", type = UmlTypeRef(name = "Int"))
            val a = act("x", "A").copy(parameters = listOf(param))
            val p =
                UmlActivityNode(
                    id = "pn",
                    name = "p",
                    kind = UmlActivityNodeKind.ACTIVITY_PARAMETER,
                    parameterId = "x.p",
                    partitionIds = listOf("x.A"),
                )
            run(a, act("y"), p).code("KUML-UML-E051").size shouldBe 0
        }

        test("E051 (c): two partitions with the same ID") {
            val a =
                UmlActivity(
                    id = "x",
                    name = "x",
                    partitions = listOf(UmlActivityPartition(id = "d", name = "A"), UmlActivityPartition(id = "d", name = "B")),
                )
            run(a, node("n", listOf("d"))).code("KUML-UML-E051").size shouldBe 1
            run(act("x", "A"), UmlActivity(id = "y", name = "y", partitions = listOf(UmlActivityPartition(id = "x.A", name = "A"))))
                .code("KUML-UML-E051")
                .size shouldBe 1
        }

        test("E051 (d): caps and duplicate IDs at a node") {
            val many = UmlActivity(id = "x", name = "x", partitions = (1..33).map { UmlActivityPartition(id = "p$it", name = "P$it") })
            run(many).code("KUML-UML-E051").size shouldBe 1
            val ids = (1..9).map { "p$it" }
            val act9 = UmlActivity(id = "x", name = "x", partitions = ids.map { UmlActivityPartition(id = it, name = it) })
            run(act9, node("n", ids)).code("KUML-UML-E051").size shouldBe 1
            run(act("x", "A"), node("n", listOf("x.A", "x.A"))).code("KUML-UML-E051").size shouldBe 1
        }

        test("E052: weight grammar") {
            for (ok in listOf("1", "3", "*", "1000000", "007")) {
                run(edge("e", ok)).code("KUML-UML-E052").size shouldBe 0
            }
            for (bad in listOf("0", "-1", "abc", "3.5", " 3", "1000001", "", "**", "+3", "99999999", "1".repeat(100000))) {
                run(edge("e", bad)).code("KUML-UML-E052").size shouldBe 1
            }
        }

        test("E052 message does not echo long raw text") {
            val msg = run(edge("e", "x".repeat(100000))).code("KUML-UML-E052").single().message
            (msg.length < 200) shouldBe true
        }

        test("W026: node outside every partition and empty partition, parameter node excluded") {
            val param = UmlParameter(id = "x.p", name = "p", type = UmlTypeRef(name = "Int"))
            val a = act("x", "A", "B").copy(parameters = listOf(param))
            val pn = UmlActivityNode(id = "pn", name = "p", kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "x.p")
            val w = run(a, node("n1", listOf("x.A")), node("n2"), pn).code("KUML-UML-W026")
            w.map { it.subjectId }.sorted() shouldBe listOf("n2", "x.B")
            w.all { !it.isError } shouldBe true
        }

        test("hostile: very long IDs are shortened") {
            val long = "q".repeat(100000)
            val findings = run(node("n", listOf(long)))
            findings.single().message.length shouldBe
                findings
                    .single()
                    .message
                    .take(500)
                    .length
        }

        test("5000 nodes finish quickly") {
            val nodes = (1..5000).map { node("n$it", listOf("x.A")) }
            val start = System.nanoTime()
            val findings = ActivityParameterChecks.check(listOf(act("x", "A")) + nodes)
            findings.size shouldBe 0
            ((System.nanoTime() - start) / 1_000_000 < 10_000) shouldBe true
        }

        test("isValidWeight") {
            UmlActivityEdge.isValidWeight("5") shouldBe true
            UmlActivityEdge.isValidWeight("*") shouldBe true
            UmlActivityEdge.isValidWeight("0") shouldBe false
        }
        // ── UML-0090: sub-partitions ────────────────────────────────────────────────────────

        fun sub(
            id: String,
            parent: String? = null,
        ) = UmlActivityPartition(id = id, name = id, superPartitionId = parent)

        fun nested(vararg partitions: UmlActivityPartition) = UmlActivity(id = "x", name = "x", partitions = partitions.toList())

        test("the tree is a preorder with siblings in list order") {
            val tree =
                ActivityPartitionTree.of(
                    listOf(sub("a"), sub("b"), sub("a1", "a"), sub("b1", "b"), sub("a2", "a"), sub("a11", "a1")),
                )
            tree.preorder.map { it.id } shouldBe listOf("a", "a1", "a11", "a2", "b", "b1")
            tree.defects shouldBe emptyMap()
            tree.isNested shouldBe true
            tree.depthOf("a11") shouldBe 2
            tree.path("a11").map { it.id } shouldBe listOf("a", "a1", "a11")
            tree.parentOf("a2") shouldBe "a"
            tree.childrenOf("a").map { it.id } shouldBe listOf("a1", "a2")
        }

        test("a flat list keeps its order and is not nested") {
            val tree = ActivityPartitionTree.of(listOf(sub("c"), sub("a"), sub("b")))
            tree.preorder.map { it.id } shouldBe listOf("c", "a", "b")
            tree.isNested shouldBe false
        }

        test("self reference and cycles are defects, a partition hanging below a cycle stays a child") {
            val tree = ActivityPartitionTree.of(listOf(sub("s", "s"), sub("a", "b"), sub("b", "a"), sub("c", "a")))
            tree.defects shouldBe
                mapOf("s" to PartitionDefect.CYCLE, "a" to PartitionDefect.CYCLE, "b" to PartitionDefect.CYCLE)
            tree.parentOf("c") shouldBe "a"
            tree.preorder.map { it.id } shouldBe listOf("s", "a", "c", "b")
        }

        test("a third sub-level is too deep and unknown super partitions are ignored") {
            val tree = ActivityPartitionTree.of(listOf(sub("a"), sub("b", "a"), sub("c", "b"), sub("d", "c"), sub("u", "nowhere")))
            tree.defects shouldBe mapOf("u" to PartitionDefect.UNKNOWN_PARENT, "d" to PartitionDefect.TOO_DEEP)
            tree.parentOf("d") shouldBe null
            tree.parentOf("c") shouldBe "b"
        }

        test("a super partition beyond the cap counts as unknown") {
            val many = listOf(sub("child", "late")) + (1..31).map { sub("p$it") } + sub("late")
            ActivityPartitionTree.of(many).defects shouldBe mapOf("child" to PartitionDefect.UNKNOWN_PARENT)
        }

        test("E051 names unknown, foreign, cyclic and too deep super partitions") {
            val findings =
                run(
                    nested(sub("u", "nowhere"), sub("f", "y.P"), sub("s", "s"), sub("a"), sub("b", "a"), sub("c", "b"), sub("d", "c")),
                    UmlActivity(id = "y", name = "y", partitions = listOf(sub("y.P"))),
                ).code("KUML-UML-E051")
            findings.map { it.subjectId }.toSet() shouldBe setOf("u", "f", "s", "d")
            val byId = findings.associate { it.subjectId to it.message }
            byId.getValue("u").contains("unknown super partition") shouldBe true
            byId.getValue("f").contains("of another activity") shouldBe true
            byId.getValue("s").contains("sub-partition cycle") shouldBe true
            byId.getValue("d").contains("deeper than 2 levels") shouldBe true
        }

        test("a super partition without own nodes is covered, an empty subtree is reported completely") {
            val findings =
                run(
                    nested(sub("x.C"), sub("x.S", "x.C"), sub("x.I", "x.S"), sub("x.E"), sub("x.F", "x.E")),
                    node("n", listOf("x.I")),
                ).code("KUML-UML-W026")
            findings.map { it.subjectId } shouldBe listOf("x.E", "x.F")
        }

        test("the super partition is written only for sub-partitions and round-trips") {
            Json.encodeToString(UmlActivityPartition.serializer(), sub("a")) shouldBe """{"id":"a","name":"a"}"""
            val nestedActivity = nested(sub("a"), sub("b", "a"))
            val text = Json.encodeToString(UmlActivity.serializer(), nestedActivity)
            text.contains("\"superPartitionId\":\"a\"") shouldBe true
            Json.decodeFromString(UmlActivity.serializer(), text) shouldBe nestedActivity
        }

        // ── UML-0090: isDimension, isExternal, represents, edge ────────────────────────

        fun prop(
            id: String,
            parent: String? = null,
            dimension: Boolean = false,
            external: Boolean = false,
            represents: String? = null,
            edges: List<String> = emptyList(),
        ) = UmlActivityPartition(
            id = id,
            name = id,
            superPartitionId = parent,
            isDimension = dimension,
            isExternal = external,
            representsId = represents,
            edgeIds = edges,
        )

        fun withPartitions(vararg partitions: UmlActivityPartition) = UmlActivity(id = "x", name = "x", partitions = partitions.toList())

        fun flow(
            id: String,
            from: String,
            to: String,
        ) = UmlActivityEdge(id = id, sourceId = from, targetId = to)

        fun codes(
            code: String,
            vararg elements: KumlElement,
        ) = ActivityPartitionChecks.check(elements.toList()).code(code)

        test("the four properties are absent from JSON by default and round-trip") {
            Json.encodeToString(UmlActivityPartition.serializer(), prop("p")) shouldBe """{"id":"p","name":"p"}"""
            val full = prop("p", dimension = true, external = true, represents = "C", edges = listOf("e1", "e2"))
            val text = Json.encodeToString(UmlActivityPartition.serializer(), full)
            text shouldBe
                """{"id":"p","name":"p","isDimension":true,"isExternal":true,"representsId":"C","edgeIds":["e1","e2"]}"""
            Json.decodeFromString(UmlActivityPartition.serializer(), text) shouldBe full
        }

        test("E051: a sub-partition cannot be a dimension, a top-level one can") {
            codes("KUML-UML-E051", withPartitions(prop("top", dimension = true), prop("sub", parent = "top", dimension = true)))
                .map { it.subjectId } shouldBe listOf("sub")
        }

        test("E051: unknown, foreign and repeated partition edges") {
            val findings =
                codes(
                    "KUML-UML-E051",
                    UmlActivity(id = "x", name = "x", partitions = listOf(prop("p", edges = listOf("ok", "ok", "none", "away")))),
                    UmlActivity(id = "y", name = "y"),
                    node("a", owner = "x"),
                    node("b", owner = "x"),
                    node("c", owner = "y"),
                    flow("ok", "a", "b"),
                    flow("away", "a", "c"),
                )
            findings.map { it.subjectId } shouldBe listOf("p", "p", "p")
            findings[0].message.contains("twice") shouldBe true
            findings[1].message.contains("unknown edge") shouldBe true
            findings[2].message.contains("does not connect") shouldBe true
        }

        test("E051: more than the cap of partition edges is one finding, only the cap is checked") {
            val edges = (1..257).map { flow("e$it", "a", "b") }
            val elements =
                listOf<KumlElement>(withPartitions(prop("p", edges = edges.map { it.id })), node("a", owner = "x"), node("b", owner = "x"))
            val findings = ActivityPartitionChecks.check(elements + edges).code("KUML-UML-E051")
            findings.single().message.contains("more than 256 edges") shouldBe true
        }

        test("partition edges of nodes without owner are fine in the legacy single-frame form") {
            codes("KUML-UML-E051", withPartitions(prop("p", edges = listOf("e"))), node("a"), node("b"), flow("e", "a", "b"))
                .size shouldBe 0
        }

        test("W030: unknown represents, the classifier rule and its exceptions") {
            val order =
                UmlClass(
                    id = "Order",
                    name = "Order",
                    attributes = listOf(UmlProperty(id = "Order.id", name = "id", type = UmlTypeRef(name = "Int"))),
                )

            fun warned(vararg partitions: UmlActivityPartition) =
                codes("KUML-UML-W030", withPartitions(*partitions), order).map { it.subjectId }

            warned(prop("p", represents = "nothing")) shouldBe listOf("p")
            warned(prop("p", represents = "Order")) shouldBe emptyList()
            warned(prop("p", represents = "Order.id")) shouldBe emptyList()
            warned(prop("top"), prop("sub", parent = "top", represents = "Order")) shouldBe listOf("sub")
            warned(prop("top", dimension = true), prop("sub", parent = "top", represents = "Order")) shouldBe listOf("sub")
            warned(prop("top", represents = "Order"), prop("sub", parent = "top", represents = "Order")) shouldBe emptyList()
            warned(prop("top"), prop("sub", parent = "top", external = true, represents = "Order")) shouldBe emptyList()
            // only the unresolved super partition is reported
            warned(prop("top", represents = "nothing"), prop("sub", parent = "top", represents = "Order")) shouldBe listOf("top")
            codes("KUML-UML-W030", withPartitions(prop("p", represents = "n".repeat(500))), order)
                .single()
                .message.length
                .let { (it < 300) shouldBe true }
        }
    })
