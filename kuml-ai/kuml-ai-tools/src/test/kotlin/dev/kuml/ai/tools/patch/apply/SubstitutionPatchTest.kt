package dev.kuml.ai.tools.patch.apply

import dev.kuml.ai.tools.context.AnyKumlModel
import dev.kuml.ai.tools.context.ModelPatch
import dev.kuml.ai.tools.uml.UmlPatchOps
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlSubstitution
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class SubstitutionPatchTest :
    FunSpec(body = {
        test("removing an end removes the substitution") {
            val model =
                AnyKumlModel.Uml(
                    name = "m",
                    elements = listOf(UmlClass(id = "A", name = "A"), UmlClass(id = "B", name = "B"), UmlClass(id = "C", name = "C")),
                    relationships = listOf(UmlSubstitution(id = "s", clientId = "A", supplierId = "B")),
                )

            fun relationshipsAfterRemoving(id: String) =
                (
                    ModelMutationRouter.mutateFor(
                        ModelPatch.RemoveElement(patchId = "p", appliedAt = "now", diagramId = null, elementId = id),
                    )(model) as AnyKumlModel.Uml
                ).relationships.size
            relationshipsAfterRemoving("A") shouldBe 0
            relationshipsAfterRemoving("B") shouldBe 0
            relationshipsAfterRemoving("C") shouldBe 1
        }

        test("the AI parser keeps the star shorthand") {
            UmlPatchOps.parseMultiplicity("*").starShorthand shouldBe true
            UmlPatchOps.parseMultiplicity("0..*").starShorthand shouldBe false
        }
    })
