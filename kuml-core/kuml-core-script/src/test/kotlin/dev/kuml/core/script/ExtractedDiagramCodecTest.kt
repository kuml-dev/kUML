package dev.kuml.core.script

import dev.kuml.ui.UiJson
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

/**
 * Round-trip tests for [ExtractedDiagramCodec] — the wire format that carries an
 * [ExtractedDiagram] across the child-process IPC boundary. If a metamodel does
 * not survive encode→decode, the child-process evaluator would silently return
 * a degraded diagram; these tests guard that.
 *
 * V0.23.3.
 */
class ExtractedDiagramCodecTest :
    FunSpec({

        fun roundTrip(source: String): ExtractedDiagram {
            val evaluated = InProcessScriptEvaluator.evaluate(source = source)
            val success = evaluated.shouldBeInstanceOf<EvaluatedScript.Success>()
            return ExtractedDiagramCodec.decode(ExtractedDiagramCodec.encode(success.diagram))
        }

        test("UML diagram survives round-trip") {
            val decoded =
                roundTrip(
                    """
                    diagram(name = "Shop", type = DiagramType.CLASS) {
                        classOf("Order")
                    }
                    """.trimIndent(),
                )
            val uml = decoded.shouldBeInstanceOf<ExtractedDiagram.Uml>()
            uml.diagram.name shouldBe "Shop"
            uml.diagram.elements.any { (it as? dev.kuml.uml.UmlClass)?.name == "Order" } shouldBe true
        }

        test("C4 model survives round-trip and keeps the selected diagram") {
            val decoded =
                roundTrip(
                    """
                    c4Model(name = "Bank") {
                        val sys = softwareSystem("Internet Banking")
                        systemContextDiagram(name = "Context") {
                            include(sys)
                        }
                    }
                    """.trimIndent(),
                )
            val c4 = decoded.shouldBeInstanceOf<ExtractedDiagram.C4>()
            // The decoded diagram must be one of the model's own diagrams (index-selected).
            c4.model.diagrams.contains(c4.diagram) shouldBe true
        }

        test("SysML 2 model survives round-trip") {
            val decoded =
                roundTrip(
                    """
                    import dev.kuml.sysml2.dsl.sysml2Model

                    sysml2Model("Light") {
                        val initial = stateDef("Initial", isInitial = true)
                        val red = stateDef("Red")
                        transition("init", initial, red)
                        stmDiagram("Light STM") {
                            include(initial)
                            include(red)
                        }
                    }
                    """.trimIndent(),
                )
            val s2 = decoded.shouldBeInstanceOf<ExtractedDiagram.Sysml2>()
            s2.model.diagrams.contains(s2.diagram) shouldBe true
        }

        test("the script line of a SysML 2 comment survives the round-trip (Nacharbeit 45)") {
            // Script lines: 1 import, 2 blank, 3 model, 4 partDef, 5 comment
            val decoded =
                roundTrip(
                    """
                    import dev.kuml.sysml2.dsl.sysml2Model

                    sysml2Model("Noted") {
                        val a = partDef("A")
                        comment(text = "hello", firstAnchor = a, id = "n1")
                        bdd("B") { include(a) }
                    }
                    """.trimIndent(),
                )
            decoded
                .shouldBeInstanceOf<ExtractedDiagram.Sysml2>()
                .model.comments
                .single()
                .note.sourceLine shouldBe 5
        }

        // ADR-0019 wave 1d-2 — UI wireframe models cross the IPC boundary through UiJson.
        val richUi =
            """
            ui(name = "Zahlung ✓ – Überweisung", lang = "de") {
                screen(title = "Übersicht") {
                    region(kind = RegionKind.Content) {
                        form(title = "Konto") {
                            field(label = "IBAN", kind = FieldKind.Text, required = true, autocomplete = "off")
                            action(label = "Senden", intent = ActionIntent.Primary, a11y = a11y(label = "Überweisung senden"))
                        }
                    }
                    dialog(title = "Sicher?", returnFocusTo = FocusTarget.ScreenStart) {
                        action(label = "Abbrechen")
                    }
                }
            }
            """.trimIndent()

        test("a UI model survives the round-trip unchanged (dialog, a11y override, non-ASCII text)") {
            val before =
                InProcessScriptEvaluator
                    .evaluate(source = richUi)
                    .shouldBeInstanceOf<EvaluatedScript.Success>()
                    .diagram
                    .shouldBeInstanceOf<ExtractedDiagram.Ui>()
            val decoded = ExtractedDiagramCodec.decode(ExtractedDiagramCodec.encode(before)).shouldBeInstanceOf<ExtractedDiagram.Ui>()
            decoded shouldBe before
            UiJson.encode(decoded.model) shouldBe UiJson.encode(before.model)
        }

        fun uiEnvelope(payload: String): String =
            ExtractedDiagramCodec.run {
                val ok =
                    encode(
                        InProcessScriptEvaluator
                            .evaluate(source = richUi)
                            .shouldBeInstanceOf<EvaluatedScript.Success>()
                            .diagram,
                    )
                // Same envelope shape, replaced payload.
                val json =
                    kotlinx.serialization.json.Json
                        .parseToJsonElement(ok) as kotlinx.serialization.json.JsonObject
                kotlinx.serialization.json
                    .JsonObject(json + ("payload" to kotlinx.serialization.json.JsonPrimitive(payload)))
                    .toString()
            }

        test("a UI payload with an unsupported schemaVersion is rejected, never decoded as a diagram") {
            val valid =
                InProcessScriptEvaluator
                    .evaluate(source = richUi)
                    .shouldBeInstanceOf<EvaluatedScript.Success>()
                    .diagram
                    .shouldBeInstanceOf<ExtractedDiagram.Ui>()
            val tampered = UiJson.encode(valid.model).replace("\"schemaVersion\":1", "\"schemaVersion\":99")
            tampered.contains("\"schemaVersion\":99") shouldBe true
            shouldThrow<Exception> { ExtractedDiagramCodec.decode(uiEnvelope(tampered)) }
        }

        test("a UI payload with an unknown @type, an empty or a truncated payload is rejected") {
            shouldThrow<Exception> { ExtractedDiagramCodec.decode(uiEnvelope("""{"@type":"nope","name":"x"}""")) }
            shouldThrow<Exception> { ExtractedDiagramCodec.decode(uiEnvelope("")) }
            val full =
                InProcessScriptEvaluator
                    .evaluate(source = richUi)
                    .shouldBeInstanceOf<EvaluatedScript.Success>()
                    .diagram
                    .shouldBeInstanceOf<ExtractedDiagram.Ui>()
            shouldThrow<Exception> { ExtractedDiagramCodec.decode(uiEnvelope(UiJson.encode(full.model).take(60))) }
        }
    })
