package dev.kuml.io.latex

import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlDeploymentSpecLink
import dev.kuml.uml.UmlDeploymentSpecProperty
import dev.kuml.uml.UmlDeploymentSpecification
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** Wave D2: a deployment specification in TikZ: keyword, name, divider, lines and the dashed link; hostile text is escaped. */
class UmlDeploymentSpecLatexTest :
    FunSpec(body = {
        fun tex(name: String): String {
            fun bounds(y: Float) = NodeLayout(bounds = Rect(origin = Point(x = 10f, y = y), size = Size(width = 200f, height = 90f)))
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 300f),
                    nodes = mapOf(NodeId("s") to bounds(10f), NodeId("a") to bounds(200f)),
                    edges = mapOf(EdgeId("l") to EdgeRoute.Direct(source = Point(x = 90f, y = 100f), target = Point(x = 90f, y = 200f))),
                    groups = emptyMap(),
                )
            val diagram =
                KumlDiagram(
                    name = "d",
                    elements =
                        listOf(
                            UmlDeploymentSpecification(
                                id = "s",
                                name = name,
                                deploymentLocation = "/opt/a_b",
                                properties = listOf(UmlDeploymentSpecProperty(name = "p", type = "T", value = "100% & #1")),
                            ),
                            UmlArtifact(id = "a", name = "app.jar"),
                            UmlDeploymentSpecLink(id = "l", specId = "s", clientId = "a"),
                        ),
                )
            return KumlLatexRenderer.toLatex(diagram = diagram, layoutResult = layout)
        }

        test("keyword, name, lines and the dashed link") {
            val t = tex("order.xml")
            t shouldContain "\\guillemotleft{}deployment spec\\guillemotright{}"
            t shouldContain "order.xml"
            t shouldContain "deploymentLocation: /opt/a\\_b"
            t.lines().single { it.contains("\\draw[kuml-substitution") }
        }

        test("hostile text is escaped") {
            val t = tex("x\\input{evil}{}#$%")
            t shouldNotContain "\\input{evil}"
            t shouldContain "100\\% \\& \\#1"
            t.replace("\\{", "").replace("\\}", "").let { it.count { c -> c == '{' } shouldBe it.count { c -> c == '}' } }
        }
    })
