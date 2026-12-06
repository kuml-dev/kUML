package dev.kuml.cli.validate

import dev.kuml.core.model.KumlDiagram
import dev.kuml.uml.UmlSubstitution
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class StructuralValidatorSubstitutionTest :
    FunSpec(body = {
        test("unknown client and supplier are reported as warnings") {
            val diagram = KumlDiagram(name = "d", elements = listOf(UmlSubstitution(id = "s", clientId = "X", supplierId = "Y")))
            val violations = StructuralValidator.validate(diagram).filter { it.id == "DANGLING_REFERENCE" }
            violations.map { it.severity } shouldBe listOf("warning", "warning")
        }
    })
