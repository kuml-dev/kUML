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
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** Wave D8: value pin and action input pin labels in LaTeX; the owned action is no node of its own; hostile values are escaped. */
class UmlValuePinLatexTest :
    FunSpec(body = {
        val hostile = "\\input{/etc/passwd} 50% \$a & #b _c ^d ~e"
        val nodes =
            listOf(
                UmlActivity(id = "A", name = "A"),
                UmlActivityNode(
                    id = "w",
                    name = "Use",
                    kind = UmlActivityNodeKind.READ_SELF,
                    ownerActivityId = "A",
                    pins =
                        listOf(
                            UmlPin(id = "w.k", name = "k", direction = UmlPinDirection.IN, type = "T", valueText = hostile),
                            UmlPin(id = "w.in", name = "in", direction = UmlPinDirection.IN, type = "T", fromActionId = "c"),
                        ),
                ),
                UmlActivityNode(id = "c", name = "OwnedAction", kind = UmlActivityNodeKind.ACTION, ownerActivityId = "A"),
            )

        test("labels are escaped and the owned action is not drawn") {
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
                                    NodeId("w") to
                                        NodeLayout(
                                            bounds = Rect(origin = Point(x = 20f, y = 30f), size = Size(width = 300f, height = 90f)),
                                        ),
                                ),
                            edges = emptyMap(),
                            groups = emptyMap(),
                        ),
                    options = LatexRenderOptions.DEFAULT,
                )
            out shouldNotContain "\\input{"
            out shouldContain "\\%"
            out shouldContain "\\&"
            out shouldContain "\\#"
            out shouldContain "in : T = OwnedAction"
            out shouldNotContain "(n_c)"
        }
    })
