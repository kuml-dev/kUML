package dev.kuml.uml.dsl

import dev.kuml.core.dsl.deploymentDiagram
import dev.kuml.core.dsl.objectDiagram
import dev.kuml.core.dsl.packageDiagram
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlDeploymentInstanceKind
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.constraint.InstanceDeploymentChecks
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** UML-0055: node and artifact instances (Figure 9.27) in the DSL. */
class UmlDeploymentInstanceDslTest :
    FunSpec(body = {
        test("Figure 9.27: server : Server with a nested artifact instance, types not drawn") {
            val diagram =
                deploymentDiagram(name = "d") {
                    val serverType = nodeType(name = "Server")
                    val jarType = artifactType(name = "App.jar", fileName = "App.jar")
                    nodeInstance(instanceOf = serverType, name = "server") {
                        artifactInstance(instanceOf = jarType, name = "app")
                    }
                }
            val server = diagram.elements.single() as UmlInstanceSpecification
            server.id shouldBe "server@Server"
            server.deploymentKind shouldBe UmlDeploymentInstanceKind.NODE
            server.classifierNames shouldBe listOf("Server")
            val app = server.deployedInstances.single()
            app.deploymentKind shouldBe UmlDeploymentInstanceKind.ARTIFACT
            app.id shouldBe "server@Server::app@App.jar"
            InstanceDeploymentChecks.check(diagram.elements).shouldBeEmpty()
        }

        test("the kind follows the node type: device and execution environment") {
            val diagram =
                deploymentDiagram(name = "d") {
                    nodeInstance(instanceOf = deviceType(name = "Phone"), name = "p")
                    nodeInstance(instanceOf = executionEnvironmentType(name = "JVM"), name = "j")
                    nodeInstance(name = "plain")
                    nodeInstance(instanceOf = nodeType(name = "Anon"))
                }
            diagram.elements.map { (it as UmlInstanceSpecification).deploymentKind } shouldBe
                listOf(
                    UmlDeploymentInstanceKind.DEVICE,
                    UmlDeploymentInstanceKind.EXECUTION_ENVIRONMENT,
                    UmlDeploymentInstanceKind.NODE,
                    UmlDeploymentInstanceKind.NODE,
                )
        }

        test("deploy between instances builds a «deploy» dependency; wrong ends are rejected") {
            val diagram =
                deploymentDiagram(name = "d") {
                    val s = nodeInstance(name = "s")
                    val a = artifactInstance(name = "a")
                    deploy(artifact = a, target = s)
                    shouldThrow<IllegalArgumentException> { deploy(artifact = s, target = s) }.message shouldContain "artifact instance"
                    shouldThrow<IllegalArgumentException> { deploy(artifact = a, target = a) }.message shouldContain "node, device"
                }
            val dep = diagram.elements.filterIsInstance<UmlDependency>().single()
            dep.name shouldBe "«deploy»"
            dep.clientId shouldBe "a@"
            dep.supplierId shouldBe "s@"
        }

        test("an instance needs a name or a type; an unknown node kind is rejected") {
            deploymentDiagram(name = "d") {
                shouldThrow<IllegalArgumentException> { nodeInstance() }.message shouldContain "name or a type"
                shouldThrow<IllegalArgumentException> { artifactInstance() }.message shouldContain "name or a type"
                shouldThrow<IllegalArgumentException> {
                    nodeInstance(instanceOf = dev.kuml.uml.UmlNode(id = "x", name = "X", nodeKind = "foo"), name = "i")
                }.message shouldContain "unknown kind"
            }
        }

        test("slots on node and artifact instances") {
            val diagram =
                deploymentDiagram(name = "d") {
                    nodeInstance(name = "s") { slot(feature = "ip", value = literal("10.0.0.1")) }
                    artifactInstance(name = "a") { slot(feature = "version", value = literal(2)) }
                }
            diagram.elements.map { (it as UmlInstanceSpecification).slots.single().featureName } shouldBe listOf("ip", "version")
        }

        test("a plain instance is rejected in a deployment diagram") {
            shouldThrow<IllegalArgumentException> {
                deploymentDiagram(name = "d") {
                    addNamedElement(UmlInstanceSpecification(id = "i", name = "i"))
                }
            }.message shouldContain "objectDiagram"
        }

        test("object diagram accepts node instances via instanceOf(node = ...), named and positional") {
            val diagram =
                objectDiagram(name = "o") {
                    val server = nodeType(name = "Server")
                    instanceOf(node = server, name = "a")
                    instanceOf(node = server, name = "b")
                    instanceOf(artifact = artifactType(name = "X"), name = "x")
                }
            diagram.elements.map { (it as UmlInstanceSpecification).deploymentKind } shouldBe
                listOf(UmlDeploymentInstanceKind.NODE, UmlDeploymentInstanceKind.NODE, UmlDeploymentInstanceKind.ARTIFACT)
        }

        test("object diagram rejects a node or artifact element and names the replacement") {
            shouldThrow<IllegalArgumentException> {
                objectDiagram(name = "o") { addNamedElement(dev.kuml.uml.UmlNode(id = "n", name = "N")) }
            }.message shouldContain "nodeType"
            shouldThrow<IllegalArgumentException> {
                objectDiagram(name = "o") { addNamedElement(dev.kuml.uml.UmlArtifact(id = "a", name = "A")) }
            }.message shouldContain "artifactType"
        }

        test("an instance can be a package member; directly in a package diagram it is still rejected") {
            val diagram =
                packageDiagram(name = "p") {
                    packageOf(name = "ops") {
                        instanceOf(node = nodeType(name = "Server"), name = "s") {
                            nodeInstance(name = "inner")
                        }
                        instanceOf(classifier = dev.kuml.uml.UmlClass(id = "C", name = "C"), name = "c")
                    }
                }
            val pkg = diagram.elements.single() as UmlPackage
            pkg.members.size shouldBe 2
            (pkg.members.first() as UmlInstanceSpecification).deployedInstances.size shouldBe 1
            shouldThrow<IllegalArgumentException> {
                packageDiagram(name = "p") { addNamedElement(UmlInstanceSpecification(id = "i", name = "i")) }
            }.message shouldContain "member of a package"
        }
    })
