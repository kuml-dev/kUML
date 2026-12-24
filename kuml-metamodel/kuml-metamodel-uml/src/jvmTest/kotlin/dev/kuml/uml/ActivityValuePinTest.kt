package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.ActivityParameterChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json

/** Wave D8: value pins and action input pins, their labels, JSON and `KUML-UML-E094` to `E104`, `W046`, `W048`. */
class ActivityValuePinTest :
    FunSpec(body = {
        val json =
            Json {
                serializersModule = UmlSerializersModule
                classDiscriminator = "@type"
            }
        val activity = UmlActivity(id = "A", name = "A")

        fun pin(
            node: String,
            name: String,
            dir: UmlPinDirection = UmlPinDirection.IN,
            type: String? = null,
            value: String? = null,
            from: String? = null,
        ) = UmlPin(id = "$node.$name", name = name, direction = dir, type = type, valueText = value, fromActionId = from)

        fun action(
            id: String,
            pins: List<UmlPin>,
            kind: UmlActivityNodeKind = UmlActivityNodeKind.ACTION,
            owner: String = "A",
            parent: String? = null,
            name: String = id,
        ) = UmlActivityNode(id = id, name = name, kind = kind, pins = pins, ownerActivityId = owner, parentNodeId = parent)

        fun leaf(
            id: String,
            type: String? = "Money",
        ) = action(id, listOf(pin(id, "result", UmlPinDirection.OUT, type)))

        fun codes(vararg elements: KumlElement) = ActivityParameterChecks.check(listOf(activity) + elements.toList()).map { it.code }

        fun count(
            code: String,
            vararg elements: KumlElement,
        ) = codes(*elements).count { it == code }

        test("the new fields are appended to the pin and the new JSON is absent when unused") {
            val plain = json.encodeToString(UmlPin.serializer(), UmlPin(id = "p", name = "p", direction = UmlPinDirection.IN))
            plain shouldNotContain "valueText"
            plain shouldNotContain "fromActionId"
            plain shouldNotContain "resolvedExpression"
            val value = pin("n", "rate", value = "0.1")
            json.decodeFromString(UmlPin.serializer(), json.encodeToString(UmlPin.serializer(), value)) shouldBe value
            val from = pin("n", "base", from = "r")
            json.encodeToString(UmlPin.serializer(), from) shouldContain "fromActionId"
            json.decodeFromString(UmlPin.serializer(), """{"id":"o","name":"o","direction":"IN"}""").isValuePin shouldBe false
        }

        test("the resolved expression is a view: it is never serialized") {
            val p = pin("n", "base", from = "r").copy(resolvedExpression = "subtotal")
            json.encodeToString(UmlPin.serializer(), p) shouldNotContain "subtotal"
            json.decodeFromString(UmlPin.serializer(), json.encodeToString(UmlPin.serializer(), p)).resolvedExpression shouldBe null
        }

        test("the label of a value pin shows the value, shortened to 40 characters; the full label keeps 200") {
            pin("n", "rate", type = "Real", value = "0.1").displayLabel() shouldBe "rate : Real = 0.1"
            val long = "x".repeat(150)
            val label = pin("n", "rate", value = long).displayLabel()
            label shouldBe "rate = " + "x".repeat(39) + "\u2026"
            pin("n", "rate", value = long).fullLabel() shouldBe "rate = $long"
            pin("n", "rate", value = "a\nb\tc").displayLabel() shouldBe "rate = a b c"
            pin("n", "rate", value = "x".repeat(500)).fullLabel().length shouldBe "rate = ".length + 200
        }

        test("an action input pin without a resolved view shows an ellipsis, a plain pin is unchanged") {
            pin("n", "base", from = "r").displayLabel() shouldBe "base = \u2026"
            pin("n", "plain", type = "T").displayLabel() shouldBe "plain : T"
        }

        test("expressions are written Display(args) up to three levels, then an ellipsis") {
            val l3 = action("l3", listOf(pin("l3", "o", UmlPinDirection.OUT)), name = "l3")
            val l2 = action("l2", listOf(pin("l2", "a", from = "l3"), pin("l2", "o", UmlPinDirection.OUT)), name = "l2")
            val l1 = action("l1", listOf(pin("l1", "a", from = "l2"), pin("l1", "o", UmlPinDirection.OUT)), name = "l1")
            val owner = action("w", listOf(pin("w", "x", from = "l1")))
            val byId = listOf(l1, l2, l3, owner).associateBy { it.id }
            UmlPinExpressions.expression(from = "l1", byId = byId) shouldBe "l1(l2(l3))"
            val l0 = action("l0", listOf(pin("l0", "a", from = "l1"), pin("l0", "o", UmlPinDirection.OUT)), name = "l0")
            UmlPinExpressions.expression(from = "l0", byId = byId + ("l0" to l0)) shouldBe "l0(l1(l2(\u2026)))"
            UmlPinExpressions.expression(from = "missing", byId = byId) shouldBe "\u2026"
        }

        test("an expression of a cycle terminates and stays within 40 characters") {
            val a = action("a", listOf(pin("a", "x", from = "b"), pin("a", "o", UmlPinDirection.OUT)), name = "a")
            val b = action("b", listOf(pin("b", "x", from = "a"), pin("b", "o", UmlPinDirection.OUT)), name = "b")
            val text = UmlPinExpressions.expression(from = "a", byId = listOf(a, b).associateBy { it.id })
            text shouldBe "a(b(\u2026))"
            // wide and shared: 32 pins that all name the same action must not blow up
            val shared = action("s", listOf(pin("s", "o", UmlPinDirection.OUT)), name = "shared")
            val wide =
                action("wide", (1..32).map { pin("wide", "p$it", from = "s") } + pin("wide", "o", UmlPinDirection.OUT), name = "wide")
            val t = UmlPinExpressions.expression(from = "wide", byId = listOf(shared, wide).associateBy { it.id })
            (t.length <= UmlPin.MAX_EXPR_CHARS) shouldBe true
        }

        test("embeddedActionIds names the owned actions that exist; resolve is idempotent and keeps plain nodes") {
            val r = leaf("r")
            val owner = action("w", listOf(pin("w", "x", from = "r"), pin("w", "y", from = "gone")))
            val other = leaf("other")
            UmlPinExpressions.embeddedActionIds(listOf(r, owner, other)) shouldBe setOf("r")
            UmlPinExpressions.embeddedActionIds(listOf(r, other)) shouldBe emptySet()
            val once = UmlPinExpressions.resolve(nodes = listOf(r, owner, other))
            once[0] shouldBe r
            once[2] shouldBe other
            once[1].pins[0].resolvedExpression shouldBe "r"
            UmlPinExpressions.resolve(nodes = once) shouldBe once
        }

        test("a well-formed value pin and a nested action input pin have no finding") {
            val leafRead = leaf("r")
            val add =
                action(
                    "add",
                    listOf(pin("add", "a", from = "r1"), pin("add", "b", from = "r2"), pin("add", "sum", UmlPinDirection.OUT, "Money")),
                )
            val owner =
                action(
                    "w",
                    listOf(
                        pin("w", "rate", type = "Real", value = "0.1"),
                        pin("w", "base", type = "Money", from = "r"),
                        pin("w", "total", type = "Money", from = "add"),
                    ),
                )
            val findings =
                ActivityParameterChecks
                    .check(listOf(activity, owner, leafRead, add, leaf("r1"), leaf("r2")))
                    .filter {
                        it.code.startsWith("KUML-UML-E09") ||
                            it.code.startsWith("KUML-UML-E10") ||
                            it.code in setOf("KUML-UML-W046", "KUML-UML-W048")
                    }
            findings.shouldBeEmpty()
        }

        test("E094 a value or an action on an output pin") {
            count("KUML-UML-E094", action("w", listOf(pin("w", "o", UmlPinDirection.OUT, value = "1")))) shouldBe 1
            count("KUML-UML-E094", action("w", listOf(pin("w", "o", UmlPinDirection.OUT, from = "r"))), leaf("r")) shouldBe 1
            count("KUML-UML-E094", action("w", listOf(pin("w", "i", value = "1")))) shouldBe 0
        }

        test("E095 both a value and a fromAction") {
            count("KUML-UML-E095", action("w", listOf(pin("w", "i", value = "1", from = "r"))), leaf("r")) shouldBe 1
            count("KUML-UML-E095", action("w", listOf(pin("w", "i", from = "r"))), leaf("r")) shouldBe 0
        }

        test("E096 an edge ends at a value pin; W046 an edge ends at an action input pin") {
            val owner = action("w", listOf(pin("w", "v", value = "1"), pin("w", "a", from = "r")))
            val src = leaf("src")
            val toValue =
                UmlActivityEdge(
                    id = "e1",
                    sourceId = "src",
                    targetId = "w",
                    isObjectFlow = true,
                    sourcePinId = "src.result",
                    targetPinId = "w.v",
                )
            val toAction =
                UmlActivityEdge(
                    id = "e2",
                    sourceId = "src",
                    targetId = "w",
                    isObjectFlow = true,
                    sourcePinId = "src.result",
                    targetPinId = "w.a",
                )
            count("KUML-UML-E096", owner, leaf("r"), src, toValue) shouldBe 1
            count("KUML-UML-E096", owner, leaf("r"), src, toAction) shouldBe 0
            count("KUML-UML-W046", owner, leaf("r"), src, toAction) shouldBe 1
            count("KUML-UML-W046", owner, leaf("r"), src, toValue) shouldBe 0
        }

        test("E097 the fromAction is missing, foreign or no action") {
            count("KUML-UML-E097", action("w", listOf(pin("w", "i", from = "nope")))) shouldBe 1
            count(
                "KUML-UML-E097",
                action("w", listOf(pin("w", "i", from = "r"))),
                action("r", listOf(pin("r", "o", UmlPinDirection.OUT)), owner = "B"),
            ) shouldBe
                1
            val decision = UmlActivityNode(id = "r", name = "r", kind = UmlActivityNodeKind.DECISION, ownerActivityId = "A")
            count("KUML-UML-E097", action("w", listOf(pin("w", "i", from = "r"))), decision) shouldBe 1
            count("KUML-UML-E097", action("w", listOf(pin("w", "i", from = "r"))), leaf("r")) shouldBe 0
            // a value specification action is a valid fromAction
            val vs = action("r", listOf(pin("r", "o", UmlPinDirection.OUT)), kind = UmlActivityNodeKind.VALUE_SPECIFICATION)
            count("KUML-UML-E097", action("w", listOf(pin("w", "i", from = "r"))), vs) shouldBe 0
        }

        test("E098 the fromAction needs exactly one output pin") {
            count("KUML-UML-E098", action("w", listOf(pin("w", "i", from = "r"))), action("r", emptyList())) shouldBe 1
            val two = action("r", listOf(pin("r", "a", UmlPinDirection.OUT), pin("r", "b", UmlPinDirection.OUT)))
            count("KUML-UML-E098", action("w", listOf(pin("w", "i", from = "r"))), two) shouldBe 1
            count("KUML-UML-E098", action("w", listOf(pin("w", "i", from = "r"))), leaf("r")) shouldBe 0
        }

        test("E099 an input pin of the fromAction is no action input pin") {
            val withValue = action("r", listOf(pin("r", "v", value = "1"), pin("r", "o", UmlPinDirection.OUT)))
            val msg =
                ActivityParameterChecks
                    .check(listOf(activity, action("w", listOf(pin("w", "i", from = "r"))), withValue))
                    .single { it.code == "KUML-UML-E099" }
                    .message
            msg shouldContain "value specification action"
            val plain = action("r", listOf(pin("r", "p"), pin("r", "o", UmlPinDirection.OUT)))
            count("KUML-UML-E099", action("w", listOf(pin("w", "i", from = "r"))), plain) shouldBe 1
        }

        test("E100 an edge touches the fromAction") {
            val owner = action("w", listOf(pin("w", "i", from = "r")))
            val flow = UmlActivityEdge(id = "e", sourceId = "r", targetId = "other")
            count("KUML-UML-E100", owner, leaf("r"), leaf("other"), flow) shouldBe 1
            count("KUML-UML-E100", owner, leaf("r"), leaf("other")) shouldBe 0
        }

        test("E101 the fromAction has two owners, or is also a child of a structured node") {
            val a = action("w", listOf(pin("w", "i", from = "r")))
            val b = action("v", listOf(pin("v", "i", from = "r")))
            count("KUML-UML-E101", a, b, leaf("r")) shouldBe 2
            count("KUML-UML-E101", a, leaf("r")) shouldBe 0
            count("KUML-UML-E101", a, action("r", listOf(pin("r", "o", UmlPinDirection.OUT)), parent = "seq")) shouldBe 1
        }

        test("E102 cycles terminate: self reference, two nodes, three nodes") {
            count("KUML-UML-E102", action("w", listOf(pin("w", "i", from = "w")))) shouldBe 1
            val a = action("a", listOf(pin("a", "i", from = "b"), pin("a", "o", UmlPinDirection.OUT)))
            val b = action("b", listOf(pin("b", "i", from = "a"), pin("b", "o", UmlPinDirection.OUT)))
            count("KUML-UML-E102", a, b) shouldBe 1
            count("KUML-UML-E103", a, b) shouldBe 0
            val c1 = action("c1", listOf(pin("c1", "i", from = "c2"), pin("c1", "o", UmlPinDirection.OUT)))
            val c2 = action("c2", listOf(pin("c2", "i", from = "c3"), pin("c2", "o", UmlPinDirection.OUT)))
            val c3 = action("c3", listOf(pin("c3", "i", from = "c1"), pin("c3", "o", UmlPinDirection.OUT)))
            count("KUML-UML-E102", c1, c2, c3) shouldBe 1
        }

        test("E103 a chain deeper than eight is reported, a chain of eight is not") {
            fun chain(length: Int): List<UmlActivityNode> =
                (0..length).map { i ->
                    val pins = if (i < length) listOf(pin("n$i", "i", from = "n${i + 1}")) else emptyList()
                    action("n$i", pins + pin("n$i", "o", UmlPinDirection.OUT))
                }
            // n0 owns n1 (depth 1) ... n8 (depth 8): allowed; n9 would be depth 9
            count("KUML-UML-E103", *chain(8).toTypedArray()) shouldBe 0
            count("KUML-UML-E103", *chain(9).toTypedArray()) shouldBe 1
            // a very long chain stays linear and reports once
            count("KUML-UML-E103", *chain(3000).toTypedArray()) shouldBe 1
        }

        test("E104 a value longer than 200 characters") {
            count("KUML-UML-E104", action("w", listOf(pin("w", "v", value = "x".repeat(201))))) shouldBe 1
            count("KUML-UML-E104", action("w", listOf(pin("w", "v", value = "x".repeat(200))))) shouldBe 0
        }

        test("W048 the pin type and the type of the fromAction output differ") {
            val owner = action("w", listOf(pin("w", "i", type = "Money", from = "r")))
            count("KUML-UML-W048", owner, leaf("r", type = "Text")) shouldBe 1
            count("KUML-UML-W048", owner, leaf("r", type = "Money")) shouldBe 0
            count("KUML-UML-W048", owner, leaf("r", type = null)) shouldBe 0
        }

        test("a chain error does not cascade into a flood of findings") {
            val findings = ActivityParameterChecks.check(listOf(activity, action("a", listOf(pin("a", "i", from = "a")))))
            findings.filter { it.code.startsWith("KUML-UML-E10") || it.code.startsWith("KUML-UML-E09") }.shouldHaveSize(1)
        }
    })
