package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.ActivityDataStoreHandlerChecks
import dev.kuml.uml.constraint.ActivityParameterChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.Json

/** Wave D1: data store nodes and exception handlers; JSON stability and `E065`, `E066`, `W032`. */
class ActivityDataStoreHandlerTest :
    FunSpec(body = {
        fun node(
            id: String,
            kind: UmlActivityNodeKind = UmlActivityNodeKind.ACTION,
            pins: List<UmlPin> = emptyList(),
        ) = UmlActivityNode(id = id, name = id, kind = kind, pins = pins)

        val inPin = UmlPin(id = "body.ex", name = "ex", direction = UmlPinDirection.IN)

        fun handler(
            id: String = "h1",
            protectedId: String = "p",
            body: String = "b",
            pin: String = "body.ex",
            types: List<String> = listOf("IOException"),
        ) = UmlExceptionHandler(
            id = id,
            protectedNodeId = protectedId,
            handlerBodyId = body,
            exceptionInputPinId = pin,
            exceptionTypes = types,
        )

        fun check(
            handlers: List<UmlExceptionHandler>,
            vararg extra: KumlElement,
            nodes: List<UmlActivityNode> = listOf(node("p"), node("b", pins = listOf(inPin))),
        ) = ActivityParameterChecks.check(
            listOf(UmlActivity(id = "a", name = "a", exceptionHandlers = handlers)) + nodes + extra.toList(),
        )

        fun codes(findings: List<dev.kuml.uml.constraint.UmlReferenceFinding>) = findings.map { it.code }

        test("JSON of an activity without handlers stays byte-identical") {
            Json.encodeToString(UmlActivity.serializer(), UmlActivity(id = "a", name = "a")) shouldBe """{"id":"a","name":"a"}"""
        }

        test("handlers round-trip through JSON") {
            val a = UmlActivity(id = "a", name = "a", exceptionHandlers = listOf(handler()))
            val text = Json.encodeToString(UmlActivity.serializer(), a)
            text shouldContain "exceptionHandlers"
            Json.decodeFromString(UmlActivity.serializer(), text) shouldBe a
        }

        test("a valid handler and a data store with object flows give no finding") {
            val ds = node("ds", UmlActivityNodeKind.DATA_STORE)
            val flow = UmlActivityEdge(id = "e", sourceId = "p", targetId = "ds", isObjectFlow = true)
            check(listOf(handler()), ds, flow).filter { it.code.startsWith("KUML-UML-E06") }.shouldBeEmpty()
            check(listOf(handler()), ds, flow).filter { it.code == ActivityDataStoreHandlerChecks.HANDLER_AMBIGUOUS }.shouldBeEmpty()
        }

        test("E065 for control flow and pins on a data store") {
            val ds =
                node("ds", UmlActivityNodeKind.DATA_STORE, pins = listOf(UmlPin(id = "ds.p", name = "p", direction = UmlPinDirection.IN)))
            val flow = UmlActivityEdge(id = "e", sourceId = "p", targetId = "ds")
            codes(check(emptyList(), ds, flow)).count { it == ActivityDataStoreHandlerChecks.DATA_STORE_INVALID } shouldBe 2
        }

        test("E065 for a data store as protected node or body") {
            val ds = node("ds", UmlActivityNodeKind.DATA_STORE)
            val r = check(listOf(handler(protectedId = "ds")), ds)
            codes(r).count { it == ActivityDataStoreHandlerChecks.DATA_STORE_INVALID } shouldBe 1
            val r2 = check(listOf(handler(body = "ds")), ds)
            codes(r2).count { it == ActivityDataStoreHandlerChecks.DATA_STORE_INVALID } shouldBe 1
        }

        test("E066 unknown protected node") {
            val r = check(listOf(handler(protectedId = "zz")))
            r.first { it.code == ActivityDataStoreHandlerChecks.HANDLER_INVALID }.message shouldContain "unknown node"
        }

        test("E066 not executable protected node") {
            val r = check(listOf(handler(protectedId = "i")), node("i", UmlActivityNodeKind.INITIAL))
            r.any { it.code == ActivityDataStoreHandlerChecks.HANDLER_INVALID && it.message.contains("not an executable") } shouldBe true
        }

        test("E066 body with an incoming edge") {
            val edge = UmlActivityEdge(id = "e", sourceId = "p", targetId = "b")
            check(listOf(handler()), edge).any {
                it.code == ActivityDataStoreHandlerChecks.HANDLER_INVALID && it.message.contains("has activity edges")
            } shouldBe true
        }

        test("E066 control flow into a data store is E065 and a data store with a pin is rejected for pins too") {
            codes(
                check(emptyList(), node("ds", UmlActivityNodeKind.DATA_STORE), UmlActivityEdge(id = "e", sourceId = "ds", targetId = "p")),
            ) shouldBe
                listOf(ActivityDataStoreHandlerChecks.DATA_STORE_INVALID)
        }

        test("E066 wrong pin and several input pins") {
            val wrong = check(listOf(handler(pin = "nope")))
            wrong.any { it.message.contains("no input pin of the body") } shouldBe true
            val two = node("b", pins = listOf(inPin, UmlPin(id = "body.x", name = "x", direction = UmlPinDirection.IN)))
            check(listOf(handler()), nodes = listOf(node("p"), two)).any { it.message.contains("more than one input pin") } shouldBe true
        }

        test("E066 edge into the exception input pin") {
            val edge = UmlActivityEdge(id = "e", sourceId = "p", targetId = "other", targetPinId = "body.ex")
            check(
                listOf(handler()),
                edge,
                node("other"),
            ).any { it.message.contains("exception input pin") && it.message.contains("An edge") } shouldBe
                true
        }

        test("E066 empty, duplicate and oversized type lists, bad names") {
            fun msgs(types: List<String>) =
                check(listOf(handler(types = types))).filter {
                    it.code ==
                        ActivityDataStoreHandlerChecks.HANDLER_INVALID
                }
            msgs(emptyList()).any { it.message.contains("no exception type") } shouldBe true
            msgs(listOf("A", "A")).any { it.message.contains("twice") } shouldBe true
            msgs((1..9).map { "T$it" }).any { it.message.contains("more than 8") } shouldBe true
            msgs(listOf("")).any { it.message.contains("empty or longer") } shouldBe true
            msgs(listOf("x".repeat(129))).any { it.message.contains("empty or longer") } shouldBe true
        }

        test("E066 same node, different owners and duplicate handler id") {
            check(listOf(handler(body = "p"))).any { it.message.contains("same node") } shouldBe true
            val diff = listOf(node("p").copy(ownerActivityId = "x"), node("b", pins = listOf(inPin)).copy(ownerActivityId = "y"))
            check(listOf(handler()), nodes = diff).any { it.message.contains("different activities") } shouldBe true
            check(listOf(handler(), handler())).any { it.message.contains("more than once") } shouldBe true
        }

        test("W032 for two handlers with overlapping types on one node") {
            val b2 = node("b2", pins = listOf(UmlPin(id = "b2.ex", name = "ex", direction = UmlPinDirection.IN)))
            val r =
                check(
                    listOf(handler(), handler(id = "h2", body = "b2", pin = "b2.ex", types = listOf("IOException", "Other"))),
                    nodes = listOf(node("p"), node("b", pins = listOf(inPin)), b2),
                )
            codes(r).count { it == ActivityDataStoreHandlerChecks.HANDLER_AMBIGUOUS } shouldBe 1
        }

        test("W032 for handler cycles of length 2 and 3") {
            fun n(id: String) = node(id, pins = listOf(UmlPin(id = "$id.ex", name = "ex", direction = UmlPinDirection.IN)))
            val two =
                check(
                    listOf(handler("h1", "x", "y", "y.ex"), handler("h2", "y", "x", "x.ex")),
                    nodes = listOf(n("x"), n("y")),
                )
            codes(two).count { it == ActivityDataStoreHandlerChecks.HANDLER_AMBIGUOUS } shouldBe 1
            val three =
                check(
                    listOf(handler("h1", "x", "y", "y.ex"), handler("h2", "y", "z", "z.ex"), handler("h3", "z", "x", "x.ex")),
                    nodes = listOf(n("x"), n("y"), n("z")),
                )
            codes(three).count { it == ActivityDataStoreHandlerChecks.HANDLER_AMBIGUOUS } shouldBe 1
        }

        test("a long handler chain does not overflow the stack") {
            fun n(id: String) = node(id, pins = listOf(UmlPin(id = "$id.ex", name = "ex", direction = UmlPinDirection.IN)))
            val ids = (0..200).map { "n$it" }
            val hs = ids.zipWithNext().mapIndexed { i, (a, b) -> handler("h$i", a, b, "$b.ex") }
            codes(check(hs, nodes = ids.map(::n))).count { it == ActivityDataStoreHandlerChecks.HANDLER_AMBIGUOUS } shouldBe 0
        }

        test("many handlers with a shared type stay bounded in time and findings") {
            val hs = (0 until 5000).map { handler("h$it", types = listOf("X")) }
            val started = System.nanoTime()
            val findings = check(hs)
            ((System.nanoTime() - started) / 1_000_000) shouldBeLessThan 30_000L
            val w = findings.filter { it.code == ActivityDataStoreHandlerChecks.HANDLER_AMBIGUOUS }
            (w.size <= dev.kuml.uml.constraint.UmlReferenceChecks.MAX_FINDINGS + 1) shouldBe true
            codes(findings).contains(ActivityDataStoreHandlerChecks.HANDLER_INVALID) shouldBe true
        }

        test("a model without data stores and handlers gives nothing") {
            ActivityDataStoreHandlerChecks.check(listOf(node("a"))).shouldBeEmpty()
        }
    })
