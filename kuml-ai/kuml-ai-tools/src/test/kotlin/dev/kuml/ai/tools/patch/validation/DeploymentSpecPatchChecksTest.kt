package dev.kuml.ai.tools.patch.validation

import dev.kuml.ai.tools.context.AnyKumlModel
import dev.kuml.ai.tools.context.ModelPatch
import dev.kuml.ai.tools.patch.apply.ModelMutationRouter
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlDeploymentSpecLink
import dev.kuml.uml.UmlDeploymentSpecification
import dev.kuml.uml.UmlNode
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe

/** Wave D2: deployment specification checks and links in the AI patch path. */
class DeploymentSpecPatchChecksTest :
    FunSpec(body = {
        fun model(
            elements: List<dev.kuml.uml.UmlNamedElement>,
            relationships: List<dev.kuml.uml.UmlRelationship> = emptyList(),
        ) = AnyKumlModel.Uml(name = "m", elements = elements, relationships = relationships)

        test("E067 and E068 reach the patch result") {
            val warnings = mutableListOf<String>()
            val errors =
                StructuralPatchChecks.run(
                    model =
                        model(
                            elements =
                                listOf(
                                    UmlNode(id = "n", name = "N"),
                                    UmlArtifact(id = "a", name = "A"),
                                    UmlDeploymentSpecification(id = "s1", name = "x", deploymentId = "gone"),
                                    UmlDeploymentSpecification(id = "s2", name = "y", deploymentId = "d"),
                                ),
                            relationships = listOf(UmlDependency(id = "d", clientId = "a", supplierId = "n", name = "«deploy»")),
                        ),
                    warnings = warnings,
                )
            errors.map { it.code } shouldContain "KUML-UML-E067"
            errors.map { it.code } shouldContain "KUML-UML-E068"
        }

        test("a dangling link end is a warning") {
            val warnings = mutableListOf<String>()
            StructuralPatchChecks.run(
                model =
                    model(
                        elements = listOf(UmlArtifact(id = "a", name = "A")),
                        relationships = listOf(UmlDeploymentSpecLink(id = "l", specId = "gone", clientId = "a")),
                    ),
                warnings = warnings,
            )
            warnings.any { it.contains("unknown specification 'gone'") } shouldBe true
        }

        test("removing the specification or the artifact removes the link") {
            val base =
                model(
                    elements = listOf(UmlArtifact(id = "a", name = "A"), UmlDeploymentSpecification(id = "s", name = "x")),
                    relationships = listOf(UmlDeploymentSpecLink(id = "l", specId = "s", clientId = "a")),
                )

            fun links(id: String) =
                (
                    ModelMutationRouter.mutateFor(
                        ModelPatch.RemoveElement(patchId = "p", appliedAt = "now", diagramId = null, elementId = id),
                    )(base) as AnyKumlModel.Uml
                ).relationships.size
            links("s") shouldBe 0
            links("a") shouldBe 0
        }
    })
