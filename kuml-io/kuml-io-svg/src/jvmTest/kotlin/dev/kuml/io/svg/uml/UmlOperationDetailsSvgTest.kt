package dev.kuml.io.svg.uml

import dev.kuml.core.model.ClassDiagramConfig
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
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterSet
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0050: parameter sets and methods are drawn under the operation; skeleton checks, no font-dependent bytes. */
class UmlOperationDetailsSvgTest :
    FunSpec({
        val int = UmlTypeRef(name = "Int")

        fun operation(
            sets: Int = 0,
            methods: List<String> = emptyList(),
        ) = UmlOperation(
            id = "find",
            name = "find",
            parameters = listOf(UmlParameter(id = "p1", name = "order", type = int), UmlParameter(id = "p2", name = "coupon", type = int)),
            parameterSets =
                (1..sets).map { UmlParameterSet(id = "s$it", name = if (it == 1) "byOrder" else "s$it", parameterIds = listOf("p1")) },
            methodIds = methods,
        )

        fun render(
            elements: List<KumlElement>,
            config: ClassDiagramConfig? = null,
        ): String {
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 700f, height = 500f),
                    nodes =
                        elements.filterIsInstance<UmlClass>().withIndex().associate { (i, c) ->
                            NodeId(c.id) to
                                NodeLayout(
                                    bounds = Rect(origin = Point(x = 10f + 320f * i, y = 10f), size = Size(width = 300f, height = 200f)),
                                )
                        },
                    edges = emptyMap(),
                    groups = emptyMap(),
                )
            return KumlSvgRenderer.toSvg(
                diagram = KumlDiagram(name = "T", type = DiagramType.CLASS, elements = elements, config = config),
                layoutResult = layout,
                theme = PlainTheme(),
            )
        }

        fun shop(op: UmlOperation) = UmlClass(id = "Shop", name = "Shop", operations = listOf(op))

        test("the parameter sets line carries its class, the operation id and the set text") {
            val svg = render(listOf(shop(operation(sets = 2))))
            svg shouldContain "class=\"kuml-small uml-operation-parameter-sets\""
            svg shouldContain "data-operation-id=\"find\""
            svg shouldContain "{parameterSets: byOrder(order) | s2(order)}"
        }

        test("a method shows the name of a behavior found in the diagram, else the id") {
            val behavior = UmlClass(id = "sm", name = "OrderLifecycle")
            val named = render(listOf(shop(operation(methods = listOf("sm", "ghost"))), behavior))
            named shouldContain "class=\"kuml-small uml-operation-methods\""
            named shouldContain "{method: OrderLifecycle, ghost}"
        }

        test("nine sets are cut after eight") {
            render(listOf(shop(operation(sets = 9)))) shouldContain " | … (+1)}"
        }

        test("switched off, the box is drawn like the same class without sets and methods") {
            val with = render(listOf(shop(operation(sets = 2, methods = listOf("m")))), ClassDiagramConfig(showOperationDetails = false))
            val without = render(listOf(shop(operation())), ClassDiagramConfig())
            with shouldBe without
            with shouldNotContain "uml-operation"
        }

        test("inherited operations draw no detail lines") {
            val child = UmlClass(id = "Child", name = "Child")
            val svg =
                render(
                    listOf(shop(operation(sets = 1)), child, UmlGeneralization(id = "g", specificId = "Child", generalId = "Shop")),
                    ClassDiagramConfig(showInheritedMembers = true),
                )
            svg.split("uml-operation-parameter-sets").size shouldBe 2
        }

        test("the layout makes the box higher and, for a long line, wider; off keeps the size") {
            fun size(
                config: ClassDiagramConfig?,
                op: UmlOperation,
            ) = UmlContentSizeProvider(diagram = KumlDiagram(name = "T", elements = listOf(shop(op)), config = config))
                .sizeOf(elementId = "Shop", elementKind = "UmlClass")

            val plain = size(null, operation())
            val withDetails = size(null, operation(sets = 9, methods = listOf("A".repeat(60))))
            withDetails.height shouldBeGreaterThan plain.height
            withDetails.width shouldBeGreaterThan plain.width
            size(ClassDiagramConfig(showOperationDetails = false), operation(sets = 9, methods = listOf("A".repeat(60)))) shouldBe plain
        }
    })
