package dev.kuml.core.script.print

import dev.kuml.core.dsl.deploymentDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.InProcessScriptEvaluator
import dev.kuml.uml.dsl.artifactType
import dev.kuml.uml.dsl.component
import dev.kuml.uml.dsl.deviceType
import dev.kuml.uml.dsl.literal
import dev.kuml.uml.dsl.nodeType
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** UML-0055: the compiler-dialect printer writes deployment diagrams, type level and instance level, and reads them back. */
class DeploymentInstancePrinterRoundTripTest :
    StringSpec({
        fun roundTrip(original: KumlDiagram): Pair<String, KumlDiagram> {
            val printed = UmlModelDslPrinter.print(original)
            val result = InProcessScriptEvaluator.evaluate(source = printed, fileName = "deploy.kuml.kts")
            require(result is EvaluatedScript.Success) { "re-parse failed: $result\n$printed" }
            return printed to ((result as EvaluatedScript.Success).diagram as ExtractedDiagram.Uml).diagram
        }

        "nested node kinds read back to the same JSON" {
            val original =
                deploymentDiagram(name = "Nested") {
                    lateinit var runtime: dev.kuml.uml.UmlNode
                    device(name = "Server") {
                        runtime =
                            executionEnvironment(name = "JVM") {
                                artifact(name = "app.jar")
                                node(name = "Plugin host")
                            }
                        device(name = "Disk")
                    }
                    val war = artifact(name = "web.war")
                    deploy(artifact = war, node = runtime)
                }
            val (printed, again) = roundTrip(original)
            printed shouldContain "executionEnvironment(name = \"JVM\")"
            printed shouldContain "device(name = \"Disk\")"
            again.elements shouldBe original.elements
        }

        "instances with nesting, slots, deploy and a quoted name read back to the same JSON" {
            val original =
                deploymentDiagram(name = "Figure \"9.27\"") {
                    val server = nodeType(name = "Server")
                    val phone = deviceType(name = "Phone")
                    val jar = artifactType(name = "App.jar")
                    val s =
                        nodeInstance(instanceOf = server, name = "server") {
                            slot(feature = "ip", value = literal("10.0.0.\$1"))
                            artifactInstance(instanceOf = jar, name = "app")
                            nodeInstance(name = "inner")
                        }
                    val p = nodeInstance(instanceOf = phone)
                    val loose = artifactInstance(name = "loose") { slot(feature = "v", values = listOf(literal(1), literal(2))) }
                    deploy(artifact = loose, target = s)
                    deploy(artifact = loose, target = p)
                }
            val (printed, back) = roundTrip(original)
            printed shouldContain "nodeInstance("
            printed shouldContain "deviceType("
            back shouldBe original
        }

        "type-level nodes, nested artifacts, deploy and communication path also round-trip" {
            val original =
                deploymentDiagram(name = "T") {
                    val a = artifact(name = "a.jar")
                    val n1 = node(name = "N1") { artifact(name = "inner.jar") }
                    val dev = device(name = "Dev")
                    deploy(artifact = a, node = n1)
                    communicationPath(end1 = n1, end2 = dev, name = "lan")
                }
            val (_, back) = roundTrip(original)
            back shouldBe original
        }

        "wave 80: manifest, a component and an executionEnvironment with a nested artifact round-trip" {
            val original =
                deploymentDiagram(name = "M") {
                    val dev = device(name = "Gateway")
                    val env = executionEnvironment(name = "JVM") { artifact(name = "inner.jar") }
                    val jar = artifact(name = "app.jar", fileName = "app.jar")
                    val svc = component(name = "Service")
                    deploy(artifact = jar, node = env)
                    manifest(artifact = jar, element = svc)
                    manifest(artifact = jar, element = dev, name = "runs on")
                }
            val (printed, back) = roundTrip(original)
            printed shouldContain "manifest(artifact = "
            printed shouldContain "name = \"runs on\""
            back shouldBe original
        }

        "a deploy that points at an instance nested in another instance is printed through a captured variable" {
            val original =
                deploymentDiagram(name = "N") {
                    val t = nodeType(name = "T")
                    lateinit var inner: dev.kuml.uml.UmlInstanceSpecification
                    nodeInstance(instanceOf = t, name = "outer") {
                        inner = artifactInstance(name = "inner")
                    }
                    val other = nodeInstance(instanceOf = t, name = "other")
                    deploy(artifact = inner, target = other)
                }
            val (printed, back) = roundTrip(original)
            printed shouldContain "UmlInstanceSpecification? = null"
            back shouldBe original
        }
    })
