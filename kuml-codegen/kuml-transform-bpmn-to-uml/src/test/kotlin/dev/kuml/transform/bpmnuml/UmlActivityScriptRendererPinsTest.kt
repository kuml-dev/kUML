package dev.kuml.transform.bpmnuml

import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluators
import dev.kuml.uml.ParameterEffectKind
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0074: the script renderer writes pins and the script evaluates back to the same pins. */
class UmlActivityScriptRendererPinsTest :
    FunSpec({
        val pins =
            listOf(
                UmlPin(
                    id = "x",
                    name = "order",
                    direction = UmlPinDirection.IN,
                    type = "Order",
                    multiplicity = "0..*",
                    effect = ParameterEffectKind.READ,
                ),
                UmlPin(id = "y", name = "price \"net\" \$x", direction = UmlPinDirection.IN, isStream = true),
                UmlPin(id = "z", name = "receipt", direction = UmlPinDirection.OUT),
                UmlPin(id = "w", name = "failure", direction = UmlPinDirection.OUT, isException = true),
            )
        val model =
            UmlActivityModel(
                name = "Pins",
                nodes = listOf(UmlActivityNode(id = "pay", name = "Pay", kind = UmlActivityNodeKind.ACTION, pins = pins)),
                edges = emptyList(),
            )

        test("an action without pins keeps the old one-line form") {
            val plain = model.copy(nodes = listOf(UmlActivityNode(id = "p", name = "P", kind = UmlActivityNodeKind.ACTION)))
            UmlActivityScriptRenderer.render(plain) shouldContain """val p = action(name = "P")"""
        }

        test("pins are written and special characters are escaped") {
            val script = UmlActivityScriptRenderer.render(model)
            script shouldContain
                "inputPin(name = \"order\", type = \"Order\", multiplicity = \"0..*\", effect = dev.kuml.uml.ParameterEffectKind.READ)"
            script shouldContain "isException = true"
            script shouldContain "price \\\"net\\\" \\\$x"
            script shouldNotContain "price \"net\""
        }

        test("the script evaluates back to the same pins") {
            val result =
                ScriptEvaluators
                    .forMode(
                        ScriptEvaluators.MODE_IN_PROCESS,
                    ).evaluate(source = UmlActivityScriptRenderer.render(model))
            val diagram = ((result as EvaluatedScript.Success).diagram as ExtractedDiagram.Uml).diagram
            val node = diagram.elements.filterIsInstance<UmlActivityNode>().single()
            node.pins.map { it.copy(id = "") } shouldBe pins.map { it.copy(id = "") }
        }

        context("pin-bound edges (UML-0075)") {
            val a =
                UmlActivityNode(
                    id = "a",
                    name = "A",
                    kind = UmlActivityNodeKind.ACTION,
                    pins = listOf(UmlPin(id = "a.res\"x", name = "res\"x", direction = UmlPinDirection.OUT)),
                )
            val b =
                UmlActivityNode(
                    id = "b",
                    name = "B",
                    kind = UmlActivityNodeKind.ACTION,
                    pins = listOf(UmlPin(id = "b.input", name = "input", direction = UmlPinDirection.IN)),
                )

            fun scriptOf(edge: UmlActivityEdge) =
                UmlActivityScriptRenderer.render(UmlActivityModel(name = "E", nodes = listOf(a, b), edges = listOf(edge)))

            test("a bound edge writes fromPin and toPin, escaped, and the script evaluates back") {
                val edge = UmlActivityEdge(id = "e", sourceId = "a", targetId = "b", sourcePinId = "a.res\"x", targetPinId = "b.input")
                val script = scriptOf(edge)
                script shouldContain "fromPin = \"res\\\"x\""
                script shouldContain "toPin = \"input\""
                val result = ScriptEvaluators.forMode(ScriptEvaluators.MODE_IN_PROCESS).evaluate(source = script)
                val diagram = ((result as EvaluatedScript.Success).diagram as ExtractedDiagram.Uml).diagram
                val back = diagram.elements.filterIsInstance<UmlActivityEdge>().single()
                back.sourcePinId?.endsWith(".res\"x") shouldBe true
                back.targetPinId?.endsWith(".input") shouldBe true
            }

            test("an edge without pins writes the old form") {
                val script = scriptOf(UmlActivityEdge(id = "e", sourceId = "a", targetId = "b"))
                script shouldNotContain "fromPin"
                script shouldNotContain "toPin"
            }

            test("the name falls back to the ID suffix, and is dropped when the prefix does not fit") {
                scriptOf(UmlActivityEdge(id = "e", sourceId = "a", targetId = "b", targetPinId = "b.gone")) shouldContain "toPin = \"gone\""
                scriptOf(UmlActivityEdge(id = "e", sourceId = "a", targetId = "b", targetPinId = "zzz")) shouldNotContain "toPin"
            }
        }
    })
