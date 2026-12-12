package dev.kuml.cli

import dev.kuml.cli.validate.StructuralValidator
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe

/** UML-0083: `KUML-UML-E050` reaches both validation paths of the CLI, also without any activity in the diagram. */
class ActivityCallBehaviorValidationTest :
    FunSpec({
        val dangling = UmlActivityNode(id = "c", name = "c", kind = UmlActivityNodeKind.CALL_BEHAVIOR, calledActivityId = "gone")
        val diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = listOf(dangling))

        test("the structural validator reports E050 as an error") {
            val v = StructuralValidator.validate(diagram).filter { it.id == "KUML-UML-E050" }
            v.size shouldBe 1
            v.single().severity shouldBe "error"
            v.single().location shouldBe "c"
        }

        test("the findings funnel of render and validate reports E050") {
            ValidationService.findingsOf(ExtractedDiagram.Uml(diagram)).map { it.code } shouldContain "KUML-UML-E050"
        }

        test("a valid call, also a recursive one, gives no E050") {
            val ok =
                KumlDiagram(
                    name = "d",
                    type = DiagramType.ACTIVITY,
                    elements =
                        listOf(
                            UmlActivity(id = "act", name = "A"),
                            UmlActivityNode(
                                id = "c",
                                name = "c",
                                kind = UmlActivityNodeKind.CALL_BEHAVIOR,
                                calledActivityId = "act",
                                ownerActivityId = "act",
                            ),
                        ),
                )
            StructuralValidator.validate(ok).none { it.id == "KUML-UML-E050" } shouldBe true
        }

        // UML-0089: W023 is a warning in both CLI paths; a call without pins stays silent.
        fun withPins(pins: List<UmlPin>) =
            KumlDiagram(
                name = "d",
                type = DiagramType.ACTIVITY,
                elements =
                    listOf(
                        UmlActivity(id = "act", name = "A"),
                        UmlActivityNode(
                            id = "c",
                            name = "c",
                            kind = UmlActivityNodeKind.CALL_BEHAVIOR,
                            calledActivityId = "act",
                            pins = pins,
                        ),
                    ),
            )
        val stray = listOf(UmlPin(id = "c.x", name = "x", direction = UmlPinDirection.IN))

        test("W023 is reported as a warning by the structural validator and the findings funnel") {
            val v = StructuralValidator.validate(withPins(stray)).filter { it.id == "KUML-UML-W023" }
            v.size shouldBe 1
            v.single().severity shouldBe "warning"
            v.single().location shouldBe "c"
            ValidationService.findingsOf(ExtractedDiagram.Uml(withPins(stray))).map { it.code } shouldContain "KUML-UML-W023"
        }

        test("a call without pins gives no W023") {
            StructuralValidator.validate(withPins(emptyList())).none { it.id == "KUML-UML-W023" } shouldBe true
            ValidationService.findingsOf(ExtractedDiagram.Uml(withPins(emptyList()))).none { it.code == "KUML-UML-W023" } shouldBe true
        }
    })
