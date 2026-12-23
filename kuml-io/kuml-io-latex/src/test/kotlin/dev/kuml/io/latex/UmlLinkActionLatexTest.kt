package dev.kuml.io.latex

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlLinkEndData
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** Wave D6: the association actions in LaTeX: keyword, association line, flag, pins and escaping of hostile payloads. */
class UmlLinkActionLatexTest :
    FunSpec(body = {
        val nodes =
            listOf(
                UmlActivityNode(
                    id = "a",
                    name = "",
                    kind = UmlActivityNodeKind.CREATE_LINK,
                    ownerActivityId = "A",
                    associationName = "\\input{/etc/passwd} 50% \$a",
                    linkEnds = listOf(UmlLinkEndData(endName = "cu{st}omer", valuePinId = "a.customer", isReplaceAll = true)),
                    pins = listOf(UmlPin(id = "a.customer", name = "customer", direction = UmlPinDirection.IN, type = "Customer")),
                ),
                UmlActivityNode(
                    id = "c",
                    name = "Forget",
                    kind = UmlActivityNodeKind.CLEAR_ASSOCIATION,
                    ownerActivityId = "A",
                    associationName = "Places",
                ),
            )

        test("keyword, association line, flag and pins are drawn; the payload is escaped") {
            val out =
                KumlLatexRenderer.toLatex(
                    diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = nodes),
                    layoutResult =
                        LayoutResult(
                            engineId = LayoutEngineId("test"),
                            seed = 1L,
                            canvas = Size(width = 500f, height = 200f),
                            nodes =
                                mapOf(
                                    NodeId("a") to
                                        NodeLayout(
                                            bounds = Rect(origin = Point(x = 20f, y = 30f), size = Size(width = 260f, height = 90f)),
                                        ),
                                    NodeId("c") to
                                        NodeLayout(
                                            bounds = Rect(origin = Point(x = 300f, y = 30f), size = Size(width = 160f, height = 90f)),
                                        ),
                                ),
                            edges = emptyMap(),
                            groups = emptyMap(),
                        ),
                    options = LatexRenderOptions.DEFAULT,
                )
            out shouldContain "\\guillemotleft{}createLink\\guillemotright{}"
            out shouldContain "\\guillemotleft{}clearAssociation\\guillemotright{}"
            out shouldContain "replaceAll"
            out shouldContain "customer : Customer"
            out shouldContain "\\textbackslash{}input\\{/etc/passwd\\}"
            out shouldContain "cu\\{st\\}omer: replaceAll"
            out shouldNotContain "\\input{"
        }
    })
