package dev.kuml.uml.dsl

import dev.kuml.core.dsl.deploymentDiagram
import dev.kuml.uml.UmlDeploymentSpecLink
import dev.kuml.uml.UmlDeploymentSpecProperty
import dev.kuml.uml.UmlDeploymentSpecification
import dev.kuml.uml.constraint.DeploymentSpecificationChecks
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** Wave D2: `deploymentSpec(...)` of the deployment diagram builder and its round trip through the printer. */
class DeploymentSpecDslTest :
    FunSpec(body = {
        fun sample() =
            deploymentDiagram(name = "d") {
                val server = device(name = "app-server")
                val jvm = executionEnvironment(name = "JVM 21")
                val jar = artifact(name = "order-service.jar")
                val svc = component(name = "OrderService")
                val dep = deploy(artifact = jar, node = jvm)
                manifest(artifact = jar, element = svc)
                deploymentSpec(
                    name = "order-service.xml",
                    deployment = dep,
                    deploymentLocation = "/opt/app",
                    executionLocation = "local",
                ) {
                    property(name = "execution", type = "execKind", value = "thread")
                    property(name = "transaction", type = "Boolean", value = "true")
                }
                server
            }

        test("the specification and its link carry the ids and the properties in order") {
            val d = sample()
            val spec = d.elements.filterIsInstance<UmlDeploymentSpecification>().single()
            spec.id shouldBe "deploySpec::deploy::order-service.jar-->JVM 21::order-service.xml"
            spec.deploymentId shouldBe "deploy::order-service.jar-->JVM 21"
            spec.properties shouldBe
                listOf(
                    UmlDeploymentSpecProperty(name = "execution", type = "execKind", value = "thread"),
                    UmlDeploymentSpecProperty(name = "transaction", type = "Boolean", value = "true"),
                )
            val link = d.elements.filterIsInstance<UmlDeploymentSpecLink>().single()
            link.specId shouldBe spec.id
            link.clientId shouldBe "order-service.jar"
            DeploymentSpecificationChecks.check(d.elements).shouldBeEmpty()
        }

        test("a specification without a deployment has no link and is reported by the checks") {
            val d = deploymentDiagram(name = "d") { deploymentSpec(name = "x.xml") }
            d.elements.filterIsInstance<UmlDeploymentSpecLink>().shouldBeEmpty()
            DeploymentSpecificationChecks.check(d.elements).map { it.code } shouldBe listOf("KUML-UML-W033")
        }

        test("a dependency that is no deployment is refused with the diagram name") {
            val e =
                shouldThrow<IllegalArgumentException> {
                    deploymentDiagram(name = "dd") {
                        val n = node(name = "N")
                        val a = artifact(name = "A")
                        val d = deploy(artifact = a, node = n).copy(name = "uses")
                        deploymentSpec(name = "x", deployment = d)
                    }
                }
            e.message shouldContain "[dd] deploymentSpec()"
        }

        test("two specifications of the same name at one deployment get distinct ids") {
            val d =
                deploymentDiagram(name = "d") {
                    val dep = deploy(artifact = artifact(name = "A"), node = executionEnvironment(name = "E"))
                    deploymentSpec(name = "x", deployment = dep)
                    deploymentSpec(name = "x", deployment = dep)
                }
            d.elements
                .filterIsInstance<UmlDeploymentSpecification>()
                .map { it.id }
                .toSet()
                .size shouldBe 2
        }

        test("the printer writes the deployment as a variable and the specification that refers to it") {
            val script = UmlModelDslPrinter.print(diagram = sample())
            val deployLine = script.lines().single { it.contains("deploy(artifact") }
            val variable = deployLine.trim().removePrefix("val ").substringBefore(" =")
            deployLine shouldContain "val $variable = deploy("
            script shouldContain "deploymentSpec(name = \"order-service.xml\", deployment = $variable"
            script shouldContain "deploymentLocation = \"/opt/app\", executionLocation = \"local\") {"
            script shouldContain "property(name = \"execution\", type = \"execKind\", value = \"thread\")"
            script shouldContain "property(name = \"transaction\", type = \"Boolean\", value = \"true\")"
            // the link is derived: the script never names it
            script shouldNotContain "specLink"
        }

        test("a specification whose deployment is not part of the diagram is reported, not dropped silently") {
            val d = sample()
            val withoutDeploy = d.copy(elements = d.elements.filterNot { it is dev.kuml.uml.UmlDependency })
            UmlModelDslPrinter.print(diagram = withoutDeploy) shouldContain "// TODO: deployment specification"
        }
    })
