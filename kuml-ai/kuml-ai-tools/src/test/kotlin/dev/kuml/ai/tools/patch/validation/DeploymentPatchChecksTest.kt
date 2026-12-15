package dev.kuml.ai.tools.patch.validation

import dev.kuml.ai.tools.context.AnyKumlModel
import dev.kuml.ai.tools.context.ModelPatch
import dev.kuml.ai.tools.patch.apply.ModelMutationRouter
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlManifestation
import dev.kuml.uml.UmlNode
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe

/** Wave 80: deployment checks and manifestation handling in the AI patch path. */
class DeploymentPatchChecksTest :
    FunSpec(body = {
        fun model(
            elements: List<dev.kuml.uml.UmlNamedElement>,
            relationships: List<dev.kuml.uml.UmlRelationship>,
        ) = AnyKumlModel.Uml(name = "m", elements = elements, relationships = relationships)

        test("E062, E063, E064 and W031 reach the patch result") {
            val warnings = mutableListOf<String>()
            val errors =
                StructuralPatchChecks.run(
                    model =
                        model(
                            elements =
                                listOf(
                                    UmlNode(id = "n", name = "N", nodeKind = "gadget"),
                                    UmlArtifact(id = "a", name = "A"),
                                    UmlNode(
                                        id = "x",
                                        name = "X",
                                        children = listOf(UmlNode(id = "y", name = "Y")),
                                        artifacts = listOf(UmlArtifact(id = "y", name = "Y")),
                                    ),
                                ),
                            relationships =
                                listOf(
                                    UmlManifestation(id = "m", artifactId = "n", utilizedElementId = "n"),
                                    UmlDependency(id = "d", clientId = "n", supplierId = "a", name = "«deploy»"),
                                ),
                        ),
                    warnings = warnings,
                )
            errors.map { it.code } shouldContain "KUML-UML-E062"
            errors.map { it.code } shouldContain "KUML-UML-E063"
            errors.map { it.code } shouldContain "KUML-UML-E064"
            warnings.any { it.contains("unknown node kind") } shouldBe true
        }

        test("a dangling manifestation end is a warning") {
            val warnings = mutableListOf<String>()
            StructuralPatchChecks.run(
                model =
                    model(
                        elements = listOf(UmlArtifact(id = "a", name = "A")),
                        relationships = listOf(UmlManifestation(id = "m", artifactId = "a", utilizedElementId = "gone")),
                    ),
                warnings = warnings,
            )
            warnings.any { it.contains("Manifestation 'm' has unknown element 'gone'") } shouldBe true
        }

        test("removing an end removes the manifestation") {
            val base =
                model(
                    elements =
                        listOf(
                            UmlArtifact(id = "a", name = "A"),
                            UmlComponent(id = "c", name = "C"),
                            UmlComponent(id = "z", name = "Z"),
                        ),
                    relationships = listOf(UmlManifestation(id = "m", artifactId = "a", utilizedElementId = "c")),
                )

            fun after(id: String) =
                (
                    ModelMutationRouter.mutateFor(
                        ModelPatch.RemoveElement(patchId = "p", appliedAt = "now", diagramId = null, elementId = id),
                    )(base) as AnyKumlModel.Uml
                ).relationships.size
            after("a") shouldBe 0
            after("c") shouldBe 0
            after("z") shouldBe 1
        }
    })
