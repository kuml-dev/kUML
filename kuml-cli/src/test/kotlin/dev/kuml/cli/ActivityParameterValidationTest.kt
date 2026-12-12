package dev.kuml.cli

import dev.kuml.cli.validate.StructuralValidator
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterNodeRole
import dev.kuml.uml.UmlTypeRef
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

        test("UML-0078: E048 and E049 appear in the validation output") {
            val activity =
                UmlActivity(
                    id = "act",
                    name = "A",
                    parameters =
                        listOf(
                            UmlParameter(id = "act.p", name = "p", type = UmlTypeRef(name = "T"), direction = ParameterDirection.IN),
                        ),
                )
            val wrongRole =
                UmlActivityNode(
                    id = "p",
                    name = "p",
                    kind = UmlActivityNodeKind.ACTIVITY_PARAMETER,
                    parameterId = "act.p",
                    parameterRole = UmlParameterNodeRole.OUTPUT,
                )
            val stray = UmlActivityNode(id = "s", name = "s", kind = UmlActivityNodeKind.ACTION, parameterRole = UmlParameterNodeRole.INPUT)
            val d = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = listOf(activity, wrongRole, stray))
            val ids = StructuralValidator.validate(d).map { it.id }
            ids shouldContain "KUML-UML-E048"
            ids shouldContain "KUML-UML-E049"
            ValidationService.findingsOf(ExtractedDiagram.Uml(d)).map { it.code } shouldContain "KUML-UML-E048"
        }

        test("UML-0084: W024 and W025 appear as warnings in both validation paths") {
            val activity =
                UmlActivity(
                    id = "act",
                    name = "A",
                    parameters =
                        listOf(
                            UmlParameter(id = "act.a", name = "a", type = UmlTypeRef(name = "T"), direction = ParameterDirection.INOUT),
                            UmlParameter(id = "act.b", name = "b", type = UmlTypeRef(name = "T"), direction = ParameterDirection.INOUT),
                        ),
                )
            val roleOnly =
                UmlActivityNode(
                    id = "na",
                    name = "a",
                    kind = UmlActivityNodeKind.ACTIVITY_PARAMETER,
                    parameterId = "act.a",
                    parameterRole = UmlParameterNodeRole.INPUT,
                )
            val combined = UmlActivityNode(id = "nb", name = "b", kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "act.b")
            val d = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = listOf(activity, roleOnly, combined))
            val validated = StructuralValidator.validate(d).filter { it.id == "KUML-UML-W024" || it.id == "KUML-UML-W025" }
            validated.map { it.id }.toSet() shouldBe setOf("KUML-UML-W024", "KUML-UML-W025")
            validated.all { it.severity == "warning" } shouldBe true
            val findings = ValidationService.findingsOf(ExtractedDiagram.Uml(d))
            findings.map { it.code } shouldContain "KUML-UML-W024"
            findings.map { it.code } shouldContain "KUML-UML-W025"
        }
    })
