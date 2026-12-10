package dev.kuml.uml

import dev.kuml.uml.constraint.ActivityPinChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json

/** UML-0075: JSON compatibility of the edge pin fields and the checks `KUML-UML-E037` / `E038`. */
class ActivityEdgePinTest :
    FunSpec(body = {
        fun node(
            id: String,
            vararg pins: Pair<String, UmlPinDirection>,
            kind: UmlActivityNodeKind = UmlActivityNodeKind.ACTION,
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = kind,
            pins = pins.map { (n, d) -> UmlPin(id = "$id.$n", name = n, direction = d) },
        )

        val a = node("a", "result" to UmlPinDirection.OUT, "in" to UmlPinDirection.IN)
        val b = node("b", "input" to UmlPinDirection.IN, "out" to UmlPinDirection.OUT)

        fun edge(
            from: String? = "a.result",
            to: String? = "b.input",
            id: String = "e",
            source: String = "a",
            target: String = "b",
        ) = UmlActivityEdge(id = id, sourceId = source, targetId = target, sourcePinId = from, targetPinId = to)

        fun check(vararg e: UmlActivityEdge) = ActivityPinChecks.check(listOf(a, b) + e.toList())

        test("old JSON loads, an edge without pins omits the fields, pins round-trip") {
            val old = """{"id":"e","sourceId":"a","targetId":"b"}"""
            val loaded = Json.decodeFromString<UmlActivityEdge>(old)
            loaded.sourcePinId shouldBe null
            loaded.targetPinId shouldBe null
            val plain = Json.encodeToString(UmlActivityEdge.serializer(), loaded)
            plain shouldNotContain "sourcePinId"
            plain shouldNotContain "targetPinId"
            val bound = edge()
            Json.decodeFromString<UmlActivityEdge>(Json.encodeToString(UmlActivityEdge.serializer(), bound)) shouldBe bound
        }

        test("a valid pin edge, an edge without pins and a pin-less diagram have no findings") {
            check(edge()).shouldBeEmpty()
            check(edge(from = null, to = null)).shouldBeEmpty()
        }

        test("E037 unknown pin, pin of another node, pin on a non-action, unknown node") {
            check(edge(from = "a.nope")).map { it.code } shouldBe listOf(ActivityPinChecks.PIN_EDGE_UNKNOWN)
            check(edge(to = "a.in")).map { it.code } shouldBe listOf(ActivityPinChecks.PIN_EDGE_UNKNOWN)
            val decision = node("d", kind = UmlActivityNodeKind.DECISION)
            ActivityPinChecks
                .check(listOf(a, decision, edge(to = "d.x", target = "d")))
                .map { it.code } shouldBe listOf(ActivityPinChecks.PIN_EDGE_UNKNOWN)
            ActivityPinChecks.check(listOf(a, edge(to = "zz.x", target = "zz"))).map { it.code } shouldBe
                listOf(ActivityPinChecks.PIN_EDGE_UNKNOWN)
        }

        test("E037 message lists the available pin names or says none") {
            check(edge(from = "a.nope")).single().message shouldContain "available: [result, in]"
            val bare = node("c")
            ActivityPinChecks
                .check(listOf(a, bare, edge(to = "c.x", target = "c")))
                .single()
                .message shouldContain "available: none"
        }

        test("E037 message stays short with many pins and a long name") {
            val many = node("m", *(1..30).map { "pin$it" to UmlPinDirection.IN }.toTypedArray())
            val longId = "x".repeat(500)
            val msg = ActivityPinChecks.check(listOf(a, many, edge(to = longId, target = "m"))).single().message
            msg shouldContain "..."
            (msg.length < 400) shouldBe true
        }

        test("E037 is reported although no node of the diagram has pins") {
            val plainA = node("a")
            val plainB = node("b")
            ActivityPinChecks.check(listOf(plainA, plainB, edge())).map { it.code } shouldBe
                listOf(ActivityPinChecks.PIN_EDGE_UNKNOWN, ActivityPinChecks.PIN_EDGE_UNKNOWN)
        }

        test("E038 input pin as source and output pin as target") {
            check(edge(from = "a.in")).map { it.code } shouldBe listOf(ActivityPinChecks.PIN_EDGE_DIRECTION)
            check(edge(to = "b.out")).map { it.code } shouldBe listOf(ActivityPinChecks.PIN_EDGE_DIRECTION)
        }
    })
