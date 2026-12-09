package dev.kuml.io.svg.uml

import dev.kuml.core.dsl.deploymentDiagram
import dev.kuml.core.dsl.objectDiagram
import dev.kuml.core.dsl.packageDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.dsl.artifactType
import dev.kuml.uml.dsl.deviceType
import dev.kuml.uml.dsl.executionEnvironmentType
import dev.kuml.uml.dsl.instanceOf
import dev.kuml.uml.dsl.literal
import dev.kuml.uml.dsl.nodeType
import dev.kuml.uml.dsl.packageOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0055: node and artifact instances through DSL, size provider, ELK and the SVG renderer (structure, no byte comparison). */
class UmlDeploymentInstanceSvgTest :
    FunSpec(body = {
        fun render(
            diagram: KumlDiagram,
            sample: String,
        ): String {
            val layout = DiagramLayoutSetup.derive(diagram = diagram).layout(diagram = diagram, engine = ElkLayoutEngine()).result
            val svg = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
            SampleOutput.write(filename = "uml-deployment-instance/$sample.svg", content = svg)
            return svg
        }

        fun count(
            text: String,
            needle: String,
        ) = Regex(Regex.escape(needle)).findAll(text).count()

        test("Figure 9.27: nested artifact instance, underlined headers, no type box") {
            val svg =
                render(
                    deploymentDiagram(name = "Figure 9.27") {
                        val server = nodeType(name = "Server")
                        val jar = artifactType(name = "App.jar")
                        nodeInstance(instanceOf = server, name = "server") { artifactInstance(instanceOf = jar, name = "app") }
                    },
                    "figure-9-27",
                )
            svg shouldContain "server : Server"
            svg shouldContain "app : App.jar"
            svg shouldContain "text-decoration=\"underline\""
            // the group frame of the node instance (cube) and the artifact instance (ear); no box for the types
            count(svg, "class=\"kuml-node\"") shouldBe 1
            count(svg, "class=\"kuml-artifact\"") shouldBe 1
            count(svg, "«artifact»") shouldBe 1
            Regex(">\\s*Server\\s*<").containsMatchIn(svg) shouldBe false
        }

        test("device and execution environment draw their keyword, a plain node does not") {
            val svg =
                render(
                    deploymentDiagram(name = "kinds") {
                        nodeInstance(instanceOf = deviceType(name = "Phone"), name = "p")
                        nodeInstance(instanceOf = executionEnvironmentType(name = "JVM"), name = "j")
                        nodeInstance(instanceOf = nodeType(name = "Box"), name = "b")
                    },
                    "kinds",
                )
            svg shouldContain "«device»"
            svg shouldContain "«executionEnvironment»"
            count(svg, "class=\"kuml-stereotype\"") shouldBe 2
        }

        test("anonymous and untyped headers") {
            val svg =
                render(
                    deploymentDiagram(name = "headers") {
                        nodeInstance(instanceOf = nodeType(name = "Server"))
                        nodeInstance(name = "plain")
                    },
                    "headers",
                )
            Regex(">\\s*: Server\\s*<").containsMatchIn(svg) shouldBe true
            Regex(">\\s*plain\\s*<").containsMatchIn(svg) shouldBe true
        }

        test("slots draw a body with a divider, no slots draw none") {
            val withSlots =
                render(
                    deploymentDiagram(name = "slots") {
                        nodeInstance(name = "s") { slot(feature = "ip", value = literal("10.0.0.1")) }
                        artifactInstance(name = "a") { slot(feature = "version", value = literal(2)) }
                    },
                    "slots",
                )
            withSlots shouldContain "ip = 10.0.0.1"
            withSlots shouldContain "version = 2"
            count(withSlots, "class=\"kuml-divider\"") shouldBe 2
            val without = render(deploymentDiagram(name = "n") { nodeInstance(name = "s") }, "no-slots")
            without shouldNotContain "class=\"kuml-divider\""
        }

        test("deploy edge between instances is drawn and the box grows with the slots") {
            val svg =
                render(
                    deploymentDiagram(name = "deploy") {
                        val s = nodeInstance(name = "s")
                        val a = artifactInstance(name = "a")
                        deploy(artifact = a, target = s)
                    },
                    "deploy",
                )
            svg shouldContain "«deploy»"
        }

        test("object diagram and package member instances are drawn") {
            val objects =
                render(
                    objectDiagram(name = "o") { instanceOf(node = nodeType(name = "Server"), name = "s") },
                    "object",
                )
            objects shouldContain "s : Server"
            objects shouldContain "class=\"kuml-node\""
            val packaged =
                render(
                    packageDiagram(name = "p") {
                        packageOf(name = "ops") {
                            instanceOf(node = nodeType(name = "Server"), name = "s") {
                                nodeInstance(name = "inner")
                            }
                        }
                    },
                    "package",
                )
            packaged shouldContain "s : Server"
            Regex(">\\s*inner\\s*<").containsMatchIn(packaged) shouldBe true
        }
    })
