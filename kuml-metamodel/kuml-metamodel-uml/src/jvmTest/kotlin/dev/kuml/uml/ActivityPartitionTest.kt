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
    })
