package dev.kuml.cli

import dev.kuml.cli.validate.StructuralValidator
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe

/** UML-0076: `KUML-UML-E039` reaches both validation paths of the CLI. */
class ActivityParameterValidationTest :
    FunSpec({
        // a parameter node that no activity declares
        val orphan = UmlActivityNode(id = "p", name = "p", kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "act.p")
        val diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = listOf(orphan))

        test("the structural validator reports E039 as an error") {
            val v = StructuralValidator.validate(diagram).filter { it.id == "KUML-UML-E039" }
            v.size shouldBe 1
            v.single().severity shouldBe "error"
            v.single().location shouldBe "p"
        }

        test("the findings funnel of render and validate reports E039") {
            val findings = ValidationService.findingsOf(ExtractedDiagram.Uml(diagram))
            findings.map { it.code } shouldContain "KUML-UML-E039"
        }
    })
