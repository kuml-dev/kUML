package dev.kuml.cli.validate

import dev.kuml.core.model.KumlDiagram
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlManifestation
import dev.kuml.uml.UmlNode
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe

/** Wave 80: the deployment checks `KUML-UML-E062` to `E064` and `W031` reach `kuml validate`. */
class StructuralValidatorDeploymentTest :
    FunSpec(body = {
        fun violations(vararg elements: dev.kuml.core.model.KumlElement) =
            StructuralValidator.validate(KumlDiagram(name = "d", elements = elements.toList()))

        val node = UmlNode(id = "n", name = "N")
        val artifact = UmlArtifact(id = "a", name = "A")

        test("a valid deployment with a manifestation is clean") {
            violations(
                node,
                artifact,
                UmlComponent(id = "c", name = "C"),
                UmlDependency(id = "d", clientId = "a", supplierId = "n", name = "«deploy»"),
                UmlManifestation(id = "m", artifactId = "a", utilizedElementId = "c"),
            ).shouldBe(emptyList())
        }

        test("E062: a manifestation of something that is no artifact") {
            val found = violations(node, UmlManifestation(id = "m", artifactId = "n", utilizedElementId = "n"))
            found.map { it.id } shouldContain "KUML-UML-E062"
            found.single { it.id == "KUML-UML-E062" }.severity shouldBe "error"
        }

        test("a dangling manifestation end is also a warning") {
            val found = violations(artifact, UmlManifestation(id = "m", artifactId = "a", utilizedElementId = "gone"))
            found.filter { it.id == "DANGLING_REFERENCE" }.map { it.severity } shouldBe listOf("warning")
            found.map { it.id } shouldContain "KUML-UML-E062"
        }

        test("E063: a type-level deploy in the wrong direction") {
            val found = violations(node, artifact, UmlDependency(id = "d", clientId = "n", supplierId = "a", name = "«deploy»"))
            found.map { it.id } shouldBe listOf("KUML-UML-E063")
        }

        test("E064 and W031") {
            val twice =
                UmlNode(
                    id = "x",
                    name = "X",
                    children = listOf(UmlNode(id = "y", name = "Y")),
                    artifacts = listOf(UmlArtifact(id = "y", name = "Y")),
                )
            violations(twice).map { it.id } shouldContain "KUML-UML-E064"
            val w = violations(UmlNode(id = "g", name = "G", nodeKind = "gadget")).single { it.id == "KUML-UML-W031" }
            w.severity shouldBe "warning"
        }
    })
