package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.DeploymentChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.json.Json

/** UML conformance wave 80: `UmlManifestation`, `UmlNodeKinds` and the deployment checks `E062`-`E064`, `W031`. */
class DeploymentMetamodelTest :
    FunSpec(body = {
        val json = Json { serializersModule = UmlSerializersModule }
        val serializer = PolymorphicSerializer(KumlElement::class)

        fun codes(vararg elements: KumlElement) = DeploymentChecks.check(elements.toList()).map { it.code }

        test("a manifestation survives a polymorphic round trip and writes no defaults") {
            val m: KumlElement = UmlManifestation(id = "m", artifactId = "a", utilizedElementId = "c", name = "impl")
            json.decodeFromString(serializer, json.encodeToString(serializer, m)) shouldBe m
            val bare = UmlManifestation(id = "m", artifactId = "a", utilizedElementId = "c")
            val text = json.encodeToString(UmlManifestation.serializer(), bare)
            text shouldBe """{"id":"m","artifactId":"a","utilizedElementId":"c"}"""
            text shouldNotContain "name"
            text shouldNotContain "metadata"
            text shouldNotContain "appliedStereotypes"
        }

        test("the JSON of a plain node and artifact is unchanged") {
            json.encodeToString(UmlNode.serializer(), UmlNode(id = "n", name = "N")) shouldBe """{"id":"n","name":"N"}"""
            json.encodeToString(UmlArtifact.serializer(), UmlArtifact(id = "a", name = "A")) shouldBe """{"id":"a","name":"A"}"""
        }

        test("UmlNodeKinds names the three kinds") {
            UmlNodeKinds.ALL shouldBe setOf("node", "executionEnvironment", "device")
        }

        test("a valid deployment model gives no finding") {
            val node = UmlNode(id = "n", name = "N", nodeKind = "device", artifacts = listOf(UmlArtifact(id = "a1", name = "A1")))
            val artifact = UmlArtifact(id = "a", name = "A")
            val findings =
                DeploymentChecks.check(
                    listOf(
                        node,
                        artifact,
                        UmlComponent(id = "c", name = "C"),
                        UmlDependency(id = "d", clientId = "a", supplierId = "n", name = "«deploy»"),
                        UmlManifestation(id = "m", artifactId = "a", utilizedElementId = "c"),
                    ),
                )
            findings.shouldBeEmpty()
        }

        test("E062: a manifestation whose artifact is no artifact or whose element is missing") {
            val c = UmlComponent(id = "c", name = "C")
            codes(c, UmlManifestation(id = "m", artifactId = "c", utilizedElementId = "c")) shouldBe listOf("KUML-UML-E062")
            codes(UmlArtifact(id = "a", name = "A"), UmlManifestation(id = "m", artifactId = "a", utilizedElementId = "zzz")) shouldBe
                listOf("KUML-UML-E062")
            codes(UmlManifestation(id = "m", artifactId = "gone", utilizedElementId = "gone")) shouldBe
                listOf("KUML-UML-E062", "KUML-UML-E062")
        }

        test("E063: a type-level deploy must run from an artifact to a node") {
            val n = UmlNode(id = "n", name = "N")
            val a = UmlArtifact(id = "a", name = "A")
            codes(n, a, UmlDependency(id = "d", clientId = "n", supplierId = "a", name = "«deploy»")) shouldBe listOf("KUML-UML-E063")
            codes(n, a, UmlDependency(id = "d", clientId = "a", supplierId = "n", name = "«deploy»")) shouldBe emptyList()
            // a plain dependency is not a deployment
            codes(n, a, UmlDependency(id = "d", clientId = "n", supplierId = "a")) shouldBe emptyList()
            // an unresolved end is a dangling reference, not E063
            codes(n, UmlDependency(id = "d", clientId = "n", supplierId = "gone", name = "«deploy»")) shouldBe emptyList()
        }

        test("E063 leaves instances to E023") {
            val inst =
                UmlInstanceSpecification(
                    id = "i",
                    name = "i",
                    deploymentKind = UmlDeploymentInstanceKind.NODE,
                )
            codes(
                UmlNode(id = "n", name = "N"),
                inst,
                UmlDependency(id = "d", clientId = "n", supplierId = "i", name = "«deploy»"),
            ) shouldBe
                emptyList()
        }

        test("E064: an ID used twice in the containment of a node") {
            val twice =
                UmlNode(
                    id = "n",
                    name = "N",
                    children = listOf(UmlNode(id = "x", name = "X")),
                    artifacts = listOf(UmlArtifact(id = "x", name = "X")),
                )
            codes(twice) shouldBe listOf("KUML-UML-E064")
            val selfNested = UmlNode(id = "n", name = "N", children = listOf(UmlNode(id = "n", name = "Inner")))
            codes(selfNested).contains("KUML-UML-E064") shouldBe true
        }

        test("E064: nesting deeper than the limit is reported and the walk stays iterative") {
            var node = UmlNode(id = "n0", name = "n0")
            for (i in 1..(DeploymentChecks.MAX_NODE_DEPTH + 40)) node = UmlNode(id = "n$i", name = "n$i", children = listOf(node))
            val findings = DeploymentChecks.check(listOf(node))
            findings.any { it.code == "KUML-UML-E064" && it.message.contains("deeper than") } shouldBe true
            findings.first().message shouldContain "Node"
        }

        test("W031 is a warning for an unknown node kind") {
            val findings = DeploymentChecks.check(listOf(UmlNode(id = "n", name = "N", nodeKind = "gadget")))
            findings.map { it.code } shouldBe listOf("KUML-UML-W031")
            findings.single().isError shouldBe false
            codes(UmlNode(id = "n", name = "N", nodeKind = "device")).shouldBeEmpty()
        }
    })
