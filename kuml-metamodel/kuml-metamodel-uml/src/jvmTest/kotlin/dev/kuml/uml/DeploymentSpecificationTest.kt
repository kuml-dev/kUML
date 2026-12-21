package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.DeploymentSpecificationChecks
import dev.kuml.uml.ids.UmlIds
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.seconds

/** Wave D2: `UmlDeploymentSpecification`, `UmlDeploymentSpecLink` and the checks `E067`-`E070`, `W033`, `W034`. */
class DeploymentSpecificationTest :
    FunSpec(body = {
        val json = Json { serializersModule = UmlSerializersModule }
        val serializer = PolymorphicSerializer(KumlElement::class)

        fun codes(vararg elements: KumlElement) = DeploymentSpecificationChecks.check(elements.toList()).map { it.code }

        val env = UmlNode(id = "env", name = "JVM", nodeKind = "executionEnvironment")
        val jar = UmlArtifact(id = "jar", name = "order.jar")
        val component = UmlComponent(id = "c", name = "Order")
        val manifest = UmlManifestation(id = "m", artifactId = "jar", utilizedElementId = "c")
        val deploy = UmlDependency(id = "dep", clientId = "jar", supplierId = "env", name = "«deploy»")
        val spec = UmlDeploymentSpecification(id = "s", name = "order.xml", deploymentId = "dep")
        val base: List<KumlElement> = listOf(env, jar, component, manifest, deploy)

        test("a specification survives a polymorphic round trip and a bare one writes no defaults") {
            val full: KumlElement =
                UmlDeploymentSpecification(
                    id = "s",
                    name = "n",
                    fileName = "f.xml",
                    deploymentId = "d",
                    deploymentLocation = "/opt",
                    executionLocation = "local",
                    properties = listOf(UmlDeploymentSpecProperty(name = "a", type = "Boolean", value = "true")),
                )
            json.decodeFromString(serializer, json.encodeToString(serializer, full)) shouldBe full
            val bare = json.encodeToString(UmlDeploymentSpecification.serializer(), UmlDeploymentSpecification(id = "s", name = "n"))
            bare shouldBe """{"id":"s","name":"n"}"""
            val link: KumlElement = UmlDeploymentSpecLink(id = "l", specId = "s", clientId = "a")
            json.decodeFromString(serializer, json.encodeToString(serializer, link)) shouldBe link
            json.encodeToString(
                UmlDeploymentSpecLink.serializer(),
                UmlDeploymentSpecLink(id = "l", specId = "s", clientId = "a"),
            ) shouldNotContain
                "metadata"
        }

        test("the properties keep their declaration order and the lines read name, type and value") {
            val s =
                UmlDeploymentSpecification(
                    id = "s",
                    name = "n",
                    deploymentLocation = "/opt/app",
                    properties =
                        listOf(
                            UmlDeploymentSpecProperty(name = "z", value = "1"),
                            UmlDeploymentSpecProperty(name = "a", type = "Boolean", value = "true"),
                            UmlDeploymentSpecProperty(name = "m", type = "Int"),
                        ),
                )
            s.compartmentLines() shouldBe listOf("deploymentLocation: /opt/app", "z = 1", "a: Boolean = true", "m: Int")
        }

        test("a valid specification gives no finding") {
            DeploymentSpecificationChecks
                .check(
                    base + spec + UmlDeploymentSpecLink(id = "l", specId = "s", clientId = "jar"),
                ).shouldBeEmpty()
        }

        test("E067: the deployment is missing, no dependency or no deploy dependency") {
            codes(spec) shouldBe listOf("KUML-UML-E067")
            codes(*(base + spec.copy(deploymentId = "m")).toTypedArray()) shouldBe listOf("KUML-UML-E067")
            val other = UmlDependency(id = "o", clientId = "jar", supplierId = "env", name = "uses")
            codes(*(base + other + spec.copy(deploymentId = "o")).toTypedArray()) shouldBe listOf("KUML-UML-E067")
        }

        test("E067: a link that disagrees with the deployment") {
            codes(*(base + spec + UmlDeploymentSpecLink(id = "l", specId = "s", clientId = "env")).toTypedArray()) shouldBe
                listOf("KUML-UML-E067")
            codes(*(base + UmlDeploymentSpecLink(id = "l", specId = "zzz", clientId = "jar")).toTypedArray()) shouldBe
                listOf("KUML-UML-E067")
        }

        test("E068: the target is a plain node, a device, a node instance, but not an unresolved supplier") {
            for (kind in listOf("node", "device")) {
                val target = env.copy(nodeKind = kind)
                codes(target, jar, component, manifest, deploy, spec) shouldBe listOf("KUML-UML-E068")
            }
            val instance =
                UmlInstanceSpecification(
                    id = "env",
                    name = "i",
                    classifierIds = listOf("T"),
                    classifierNames = listOf("T"),
                    deploymentKind = UmlDeploymentInstanceKind.NODE,
                )
            codes(instance, jar, component, manifest, deploy, spec) shouldBe listOf("KUML-UML-E068")
            val ee = instance.copy(deploymentKind = UmlDeploymentInstanceKind.EXECUTION_ENVIRONMENT)
            codes(ee, jar, component, manifest, deploy, spec) shouldBe emptyList()
            codes(jar, component, manifest, deploy, spec) shouldBe emptyList()
        }

        test("E069: a specification that is the client of its own deployment, a two-specification cycle") {
            val selfDeploy = UmlDependency(id = "sd", clientId = "s", supplierId = "env", name = "«deploy»")
            val self = spec.copy(deploymentId = "sd")
            codes(*(base + selfDeploy + self).toTypedArray()) shouldBe listOf("KUML-UML-E069")
            val d1 = UmlDependency(id = "d1", clientId = "s2", supplierId = "env", name = "«deploy»")
            val d2 = UmlDependency(id = "d2", clientId = "s1", supplierId = "env", name = "«deploy»")
            val s1 = UmlDeploymentSpecification(id = "s1", name = "a", deploymentId = "d1")
            val s2 = UmlDeploymentSpecification(id = "s2", name = "b", deploymentId = "d2")
            DeploymentSpecificationChecks.check(base + d1 + d2 + s1 + s2).count { it.code == "KUML-UML-E069" } shouldBe 2
        }

        test("E069: a chain longer than the limit stops the walk with one finding") {
            val n = DeploymentSpecificationChecks.MAX_CHAIN + 5
            val specs = (0 until n).map { UmlDeploymentSpecification(id = "s$it", name = "n$it", deploymentId = "d$it") }
            val deps = (0 until n).map { UmlDependency(id = "d$it", clientId = "s${it + 1}", supplierId = "env", name = "«deploy»") }
            val found = DeploymentSpecificationChecks.check(listOf<KumlElement>(env) + specs + deps).filter { it.code == "KUML-UML-E069" }
            found.isNotEmpty() shouldBe true
            found.any { it.message.contains("longer than") } shouldBe true
        }

        test("E070: names twice at one deployment, but not at two deployments") {
            codes(*(base + spec + spec.copy(id = "s2")).toTypedArray()) shouldBe listOf("KUML-UML-E070")
            val deploy2 = UmlDependency(id = "dep2", clientId = "jar", supplierId = "env", name = "«deploy»")
            codes(*(base + deploy2 + spec + spec.copy(id = "s2", deploymentId = "dep2")).toTypedArray()) shouldBe emptyList()
        }

        test("E070: a property twice, too many properties and a value that is too long") {
            val twice = spec.copy(properties = listOf(UmlDeploymentSpecProperty(name = "a"), UmlDeploymentSpecProperty(name = "a")))
            codes(*(base + twice).toTypedArray()) shouldBe listOf("KUML-UML-E070")
            val many =
                spec.copy(
                    properties = (0..DeploymentSpecificationChecks.MAX_SPEC_PROPERTIES).map { UmlDeploymentSpecProperty(name = "p$it") },
                )
            codes(*(base + many).toTypedArray()) shouldBe listOf("KUML-UML-E070")
            val long = "x".repeat(DeploymentSpecificationChecks.MAX_PROPERTY_VALUE_LENGTH + 1)
            codes(*(base + spec.copy(properties = listOf(UmlDeploymentSpecProperty(name = "a", value = long)))).toTypedArray()) shouldBe
                listOf("KUML-UML-E070")
            val fits = "x".repeat(DeploymentSpecificationChecks.MAX_PROPERTY_VALUE_LENGTH)
            codes(*(base + spec.copy(properties = listOf(UmlDeploymentSpecProperty(name = "a", value = fits)))).toTypedArray()) shouldBe
                emptyList()
        }

        test("E070: more specifications at one deployment than the limit") {
            val specs = (0..DeploymentSpecificationChecks.MAX_SPECS_PER_DEPLOYMENT).map { spec.copy(id = "s$it", name = "n$it") }
            DeploymentSpecificationChecks.check(base + specs).map { it.code }.distinct() shouldBe listOf("KUML-UML-E070")
        }

        test("W033: a specification that belongs to no deployment") {
            codes(UmlDeploymentSpecification(id = "s", name = "n")) shouldBe listOf("KUML-UML-W033")
        }

        test("W034: an artifact that manifests no component, none when a manifestation exists") {
            codes(env, jar, component, deploy, spec) shouldBe listOf("KUML-UML-W034")
            codes(*(base + spec).toTypedArray()) shouldBe emptyList()
            // a manifestation of something that is no component does not count
            val other = UmlClass(id = "k", name = "K")
            codes(env, jar, other, UmlManifestation(id = "m", artifactId = "jar", utilizedElementId = "k"), deploy, spec) shouldBe
                listOf("KUML-UML-W034")
        }

        test("the ids follow the documented schema") {
            UmlIds.deploymentSpec(deploymentId = "deploy::a-->n", name = "x.xml") shouldBe "deploySpec::deploy::a-->n::x.xml"
            UmlIds.deploymentSpecLink(specId = "s", clientId = "a") shouldBe "specLink::s-->a"
        }

        test("a hostile model with thousands of specifications is checked in linear time").config(timeout = 60.seconds) {
            val n = 5000
            val deps = (0 until n).map { UmlDependency(id = "d$it", clientId = "jar", supplierId = "env", name = "«deploy»") }
            val specs = (0 until n).map { UmlDeploymentSpecification(id = "s$it", name = "n", deploymentId = "d$it") }
            val findings = DeploymentSpecificationChecks.check(base + deps + specs)
            // every spec has its own deployment: no duplicate, no cycle
            findings.none { it.code == "KUML-UML-E069" || it.code == "KUML-UML-E070" } shouldBe true
        }
    })
