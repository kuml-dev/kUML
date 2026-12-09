package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.InstanceDeploymentChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** UML-0055: JSON compatibility and the checks `KUML-UML-E023`, `E024`, `W019`. */
class InstanceDeploymentChecksTest :
    FunSpec(body = {
        val json = Json

        fun node(
            id: String,
            kind: UmlDeploymentInstanceKind = UmlDeploymentInstanceKind.NODE,
            nested: List<UmlInstanceSpecification> = emptyList(),
        ) = UmlInstanceSpecification(
            id = id,
            name = id,
            classifierIds = listOf("T"),
            classifierNames = listOf("T"),
            deploymentKind = kind,
            deployedInstances = nested,
        )

        fun codes(vararg elements: KumlElement) = InstanceDeploymentChecks.check(elements.toList()).map { it.code }

        test("old JSON without the new fields loads and writes back identically") {
            val old = """{"id":"a","name":"a","classifierIds":["C"],"classifierNames":["C"]}"""
            val instance = json.decodeFromString<UmlInstanceSpecification>(old)
            instance.deploymentKind shouldBe null
            instance.deployedInstances.shouldBeEmpty()
            json.encodeToString(instance).contains("deploymentKind") shouldBe false
            json.encodeToString(instance).contains("deployedInstances") shouldBe false
        }

        test("new fields round-trip, nested instances included") {
            val instance = node("s", nested = listOf(node("a", UmlDeploymentInstanceKind.ARTIFACT)))
            val text = json.encodeToString(instance)
            text.contains("\"deploymentKind\":\"node\"") shouldBe true
            text.contains("\"artifact\"") shouldBe true
            json.decodeFromString<UmlInstanceSpecification>(text) shouldBe instance
        }

        test("a valid deployment has no findings") {
            val server = node("s", UmlDeploymentInstanceKind.DEVICE)
            val jar = node("a", UmlDeploymentInstanceKind.ARTIFACT)
            val dep = UmlDependency(id = "d", clientId = "a", supplierId = "s", name = "«deploy»")
            InstanceDeploymentChecks.check(listOf(server, jar, dep)).shouldBeEmpty()
        }

        test("E023 deploy from a node instance or onto an artifact instance, also mixed type and instance level") {
            val server = node("s")
            val jar = node("a", UmlDeploymentInstanceKind.ARTIFACT)
            val rawNode = UmlNode(id = "n", name = "N")
            val d1 = UmlDependency(id = "d1", clientId = "s", supplierId = "a", name = "«deploy»")
            codes(server, jar, d1) shouldBe listOf("KUML-UML-E023")
            codes(server, jar, rawNode, UmlDependency(id = "d2", clientId = "a", supplierId = "n", name = "«deploy»")) shouldBe
                listOf("KUML-UML-E023")
            codes(server, UmlDependency(id = "d3", clientId = "x", supplierId = "s", name = "«deploy»")) shouldBe listOf("KUML-UML-E023")
        }

        test("E023 ignores plain dependencies and type-level deployments") {
            val server = node("s")
            val jar = UmlArtifact(id = "x", name = "X")
            val n = UmlNode(id = "n", name = "N")
            InstanceDeploymentChecks
                .check(listOf(server, jar, n, UmlDependency(id = "d", clientId = "x", supplierId = "n", name = "«deploy»")))
                .shouldBeEmpty()
            InstanceDeploymentChecks
                .check(
                    listOf(server, UmlDependency(id = "d", clientId = "s", supplierId = "s", name = "uses")),
                ).shouldBeEmpty()
        }

        test("E024 for a nested instance without deployment kind and for an artifact holding instances") {
            val plain = UmlInstanceSpecification(id = "p", name = "p", classifierIds = listOf("C"), classifierNames = listOf("C"))
            codes(node("s", nested = listOf(plain))) shouldBe listOf("KUML-UML-E024")
            val artifactWithChildren = node("a", UmlDeploymentInstanceKind.ARTIFACT, nested = listOf(node("n")))
            codes(artifactWithChildren) shouldBe listOf("KUML-UML-E024")
        }

        test("W019 for an unnamed untyped instance and for mismatched type lists") {
            val bare = UmlInstanceSpecification(id = "b", name = "", deploymentKind = UmlDeploymentInstanceKind.NODE)
            codes(bare) shouldBe listOf("KUML-UML-W019")
            val mismatch =
                UmlInstanceSpecification(
                    id = "m",
                    name = "m",
                    classifierIds = listOf("T"),
                    deploymentKind = UmlDeploymentInstanceKind.NODE,
                )
            codes(mismatch) shouldBe listOf("KUML-UML-W019")
        }

        test("checks reach instances in packages and nested instances") {
            val pkg =
                UmlPackage(
                    id = "pk",
                    name = "pk",
                    members = listOf(node("s", nested = listOf(UmlInstanceSpecification(id = "p", name = "p")))),
                )
            codes(pkg) shouldBe listOf("KUML-UML-E024")
        }

        test("a deep nesting is walked iteratively") {
            var inner = node("n0")
            for (i in 1..2000) inner = node("n$i", nested = listOf(inner))
            InstanceDeploymentChecks.check(listOf(inner)).shouldBeEmpty()
        }

        test("a model without deployment instances returns at once") {
            InstanceDeploymentChecks
                .check(listOf(UmlInstanceSpecification(id = "i", name = "i")))
                .shouldBeEmpty()
        }
    })
