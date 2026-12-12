package dev.kuml.ai.tools.patch.validation

import dev.kuml.ai.tools.context.AnyKumlModel
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

/** UML-0089: `KUML-UML-W023` reaches the AI patch path as a warning, never as an error. */
class CallBehaviorPinWarningTest :
    FunSpec({
        fun model(pins: List<UmlPin>) =
            AnyKumlModel.Uml(
                name = "t",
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

        test("a pin that the called activity has no parameter for is a warning, not an error") {
            val warnings = mutableListOf<String>()
            val errors =
                StructuralPatchChecks.run(
                    model = model(listOf(UmlPin(id = "c.x", name = "x", direction = UmlPinDirection.IN))),
                    warnings = warnings,
                )
            errors.none { it.code == "KUML-UML-W023" } shouldBe true
            warnings.any { it.contains("input pin") } shouldBe true
        }

        test("no pins gives no warning") {
            val warnings = mutableListOf<String>()
            StructuralPatchChecks.run(model = model(emptyList()), warnings = warnings)
            warnings.shouldBeEmpty()
        }
    })
