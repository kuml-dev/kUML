package dev.kuml.io.svg.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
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
import io.kotest.matchers.shouldBe

/**
 * UML conformance wave 58: without `out`/`inout` parameters and without a node in several partitions the SVG is
 * byte-identical to the output before the wave. The golden files were produced before the change; never regenerate
 * them to make this test pass. The layouts are hand-built, the version comment is removed before comparing.
 */
class UmlWave58GoldenTest :
    FunSpec(body = {
        fun box(
            y: Float,
            h: Float = 60f,
        ) = NodeLayout(bounds = Rect(origin = Point(x = 40f, y = y), size = Size(width = 200f, height = h)))

        fun render(
            type: DiagramType,
            elements: List<KumlElement>,
            nodes: Map<String, NodeLayout>,
            edges: List<String> = emptyList(),
        ): String =
            KumlSvgRenderer.toSvg(
                diagram = KumlDiagram(name = "Golden", type = type, elements = elements),
                layoutResult =
                    LayoutResult(
                        engineId = LayoutEngineId("test"),
                        seed = 1L,
                        canvas = Size(width = 320f, height = 480f),
                        nodes = nodes.mapKeys { NodeId(it.key) },
                        edges =
                            edges.associate {
                                EdgeId(it) to EdgeRoute.Direct(source = Point(x = 140f, y = 100f), target = Point(x = 140f, y = 140f))
                            },
                        groups = emptyMap(),
                    ),
                theme = PlainTheme(),
            )

        fun check(
            file: String,
            svg: String,
        ) {
            val expected =
                checkNotNull(javaClass.getResourceAsStream("/uml-wave58/$file")) { svg }
                    .use { it.readBytes().decodeToString() }

            fun normalise(text: String) = text.replace(Regex("<!--.*?-->"), "")
            normalise(svg) shouldBe normalise(expected)
        }

        test("a class with IN parameters and a return type renders as before") {
            val op =
                UmlOperation(
                    id = "Order::pay",
                    name = "pay",
                    parameters =
                        listOf(
                            UmlParameter(id = "p1", name = "amount", type = UmlTypeRef(name = "Money")),
                            UmlParameter(id = "p2", name = "note", type = UmlTypeRef(name = "String"), defaultValue = "\"\""),
                            UmlParameter(id = "r", name = "r", type = UmlTypeRef(name = "Receipt"), direction = ParameterDirection.RETURN),
                        ),
                    returnType = UmlTypeRef(name = "Receipt"),
                )
            val cls = UmlClass(id = "Order", name = "Order", operations = listOf(op))
            check(
                file = "class-in-parameters.svg",
                svg = render(type = DiagramType.CLASS, elements = listOf(cls), nodes = mapOf("Order" to box(y = 40f, h = 110f))),
            )
        }

        fun activity(partitions: List<String>): String {
            val lanes = partitions.map { UmlActivityPartition(id = "A.$it", name = it) }
            val member = lanes.take(1).map { it.id }
            val elements: List<KumlElement> =
                listOf<KumlElement>(
                    UmlActivity(id = "A", name = "A", partitions = lanes),
                    UmlActivity(id = "check", name = "Check credit"),
                    UmlActivityNode(id = "a", name = "Ship", kind = UmlActivityNodeKind.ACTION, partitionIds = member),
                    UmlActivityNode(
                        id = "c",
                        name = "",
                        kind = UmlActivityNodeKind.CALL_BEHAVIOR,
                        calledActivityId = "check",
                        partitionIds = member,
                        pins = listOf(UmlPin(id = "c.in", name = "order", direction = UmlPinDirection.IN, type = "Order")),
                    ),
                    UmlActivityNode(id = "o", name = "Invoice", kind = UmlActivityNodeKind.OBJECT, partitionIds = member),
                    UmlActivityEdge(id = "plain", sourceId = "a", targetId = "c"),
                    UmlActivityEdge(id = "weighted", sourceId = "c", targetId = "o", weight = "2"),
                    UmlActivityEdge(id = "both", sourceId = "o", targetId = "a", guard = "ok", weight = "*"),
                )
            return render(
                type = DiagramType.ACTIVITY,
                elements = elements,
                nodes = mapOf("a" to box(y = 40f), "c" to box(y = 140f, h = 90f), "o" to box(y = 280f)),
                edges = listOf("plain", "weighted", "both"),
            )
        }

        test("an activity without partitions renders as before") {
            check(file = "activity-no-partition.svg", svg = activity(emptyList()))
        }

        test("an activity with one partition per node renders as before") {
            check(file = "activity-one-partition.svg", svg = activity(listOf("Shop")))
        }
    })
