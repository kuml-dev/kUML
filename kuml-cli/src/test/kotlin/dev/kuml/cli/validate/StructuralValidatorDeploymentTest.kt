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

/** Wave D2: the specification checks reach `kuml validate`. */
class StructuralValidatorDeploymentSpecTest :
    FunSpec(body = {
        fun violations(vararg elements: dev.kuml.core.model.KumlElement) =
            StructuralValidator.validate(KumlDiagram(name = "d", elements = elements.toList()))

        val env = UmlNode(id = "env", name = "JVM", nodeKind = "executionEnvironment")
        val jar = UmlArtifact(id = "a", name = "A")
        val component = UmlComponent(id = "c", name = "C")
        val manifest = UmlManifestation(id = "m", artifactId = "a", utilizedElementId = "c")
        val deploy = UmlDependency(id = "d", clientId = "a", supplierId = "env", name = "«deploy»")
        val spec = dev.kuml.uml.UmlDeploymentSpecification(id = "s", name = "x", deploymentId = "d")

        test("a valid specification with its link is clean") {
            violations(
                env,
                jar,
                component,
                manifest,
                deploy,
                spec,
                dev.kuml.uml.UmlDeploymentSpecLink(id = "l", specId = "s", clientId = "a"),
            ).shouldBe(emptyList())
        }

        test("E067 is an error, W033 and W034 are warnings, a dangling link end is a warning") {
            val e067 = violations(env, spec).single { it.id == "KUML-UML-E067" }
            e067.severity shouldBe "error"
            violations(dev.kuml.uml.UmlDeploymentSpecification(id = "s", name = "x")).single().let {
                it.id shouldBe "KUML-UML-W033"
                it.severity shouldBe "warning"
            }
            violations(env, jar, component, deploy, spec).single().id shouldBe "KUML-UML-W034"
            violations(jar, dev.kuml.uml.UmlDeploymentSpecLink(id = "l", specId = "gone", clientId = "a"))
                .filter { it.id == "DANGLING_REFERENCE" }
                .map { it.severity } shouldBe listOf("warning")
        }
    })
