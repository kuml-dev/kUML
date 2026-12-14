package dev.kuml.io.svg.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.profile.KumlStereotypeApplication
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML conformance wave 58: parameter directions and the partition line in SVG. */
class UmlWave58SvgTest :
    FunSpec(body = {
        fun render(
            type: DiagramType,
            id: String,
            vararg elements: KumlElement,
        ): String =
            KumlSvgRenderer.toSvg(
                diagram = KumlDiagram(name = "d", type = type, elements = elements.toList()),
                layoutResult =
                    LayoutResult(
                        engineId = LayoutEngineId("test"),
                        seed = 1L,
                        canvas = Size(width = 400f, height = 200f),
                        nodes =
                            mapOf(
                                NodeId(id) to
                                    NodeLayout(bounds = Rect(origin = Point(x = 10f, y = 10f), size = Size(width = 300f, height = 100f))),
                            ),
                        edges = emptyMap(),
                        groups = emptyMap(),
                    ),
                theme = PlainTheme(),
            )

        test("a signature shows out and inout, with a parameter stereotype in front") {
            val parameter =
                UmlParameter(
                    id = "p",
                    name = "x",
                    type = UmlTypeRef(name = "T"),
                    direction = ParameterDirection.OUT,
                    appliedStereotypes = listOf(KumlStereotypeApplication(profileNamespace = "t", stereotypeName = "S")),
                )
            val cls =
                UmlClass(id = "c", name = "C", operations = listOf(UmlOperation(id = "o", name = "f", parameters = listOf(parameter))))
            parameter.formatParameter(PlainTheme()) shouldBe "«S» out x: T"
            render(DiagramType.CLASS, "c", cls) shouldContain "«S» out x: T"
        }

        val activity =
            UmlActivity(
                id = "A",
                name = "A",
                partitions =
                    listOf(
                        UmlActivityPartition(id = "A.0", name = "First"),
                        UmlActivityPartition(id = "A.1", name = "<script>"),
                        UmlActivityPartition(id = "A.2", name = "R&D \"x\""),
                    ),
            )

        fun activityNode(kind: UmlActivityNodeKind) =
            UmlActivityNode(
                id = "n",
                name = "Ship",
                kind = kind,
                calledActivityId = "check".takeIf { kind == UmlActivityNodeKind.CALL_BEHAVIOR },
                partitionIds = listOf("A.0", "A.1", "A.2"),
                pins =
                    if (kind == UmlActivityNodeKind.CALL_BEHAVIOR) {
                        listOf(UmlPin(id = "n.in", name = "order", direction = UmlPinDirection.IN))
                    } else {
                        emptyList()
                    },
            )

        test("the partition line stands above the name and is escaped exactly once") {
            for (kind in listOf(UmlActivityNodeKind.ACTION, UmlActivityNodeKind.OBJECT, UmlActivityNodeKind.CALL_BEHAVIOR)) {
                val svg = render(DiagramType.ACTIVITY, "n", activity, activityNode(kind))
                svg shouldContain "kuml-stereotype kuml-partition-label"
                svg shouldContain "&lt;script&gt;"
                svg shouldContain "R&amp;D"
                svg shouldNotContain "<script>"
                svg shouldNotContain "&amp;amp;"
                svg shouldNotContain "&amp;lt;"
                svg shouldNotContain "&amp;quot;"
                svg.indexOf("kuml-partition-label\"") shouldBeLessThan svg.indexOf("Ship")
                if (kind == UmlActivityNodeKind.CALL_BEHAVIOR) {
                    svg shouldContain "kuml-call-rake"
                    svg shouldContain "order"
                }
            }
        }
    })
