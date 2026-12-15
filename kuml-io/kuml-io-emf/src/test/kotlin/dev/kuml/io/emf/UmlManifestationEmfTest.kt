package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlManifestation
import dev.kuml.uml.UmlNode
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.eclipse.uml2.uml.Class as EmfClass

/** Wave 80: the Eclipse path does not write the deployment metamodel; a manifestation must not make it fail. */
class UmlManifestationEmfTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun model(vararg extra: dev.kuml.core.model.KumlElement) =
            KumlModel(
                root = KumlDiagram(name = "d", type = DiagramType.CLASS, elements = listOf(UmlClass(id = "A", name = "A")) + extra),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        test("a manifestation, a node and an artifact are left out and the rest is exported unchanged") {
            val plain = UmlToEmfConverter().convert(model())
            val withDeployment =
                UmlToEmfConverter().convert(
                    model(
                        UmlNode(id = "n", name = "N"),
                        UmlArtifact(id = "x", name = "X"),
                        UmlManifestation(id = "m", artifactId = "x", utilizedElementId = "A"),
                    ),
                )
            withDeployment.ownedTypes.filterIsInstance<EmfClass>().map { it.name } shouldBe
                plain.ownedTypes.filterIsInstance<EmfClass>().map { it.name }
            withDeployment.ownedTypes.size shouldBe plain.ownedTypes.size
        }
    })
