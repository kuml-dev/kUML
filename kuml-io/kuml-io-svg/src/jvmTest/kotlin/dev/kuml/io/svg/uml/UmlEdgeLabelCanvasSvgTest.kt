package dev.kuml.io.svg.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SvgRenderOptions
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
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlElement
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlLink
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeLessThan
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe

/**
 * UML-0004: planned edge labels never reach past the frame of a class diagram. Layouts are built by hand; label rectangles
 * come from the planner the renderer itself uses, so no font metrics are involved.
 */
class UmlEdgeLabelCanvasSvgTest :
    FunSpec({
        val padding = SvgRenderOptions.DEFAULT.paddingPx
        val longName = "a very long neutral relationship name that is much wider than the whole drawing area of this diagram"

        fun node(
            x: Float,
            y: Float,
        ) = NodeLayout(bounds = Rect(origin = Point(x = x, y = y), size = Size(width = 80f, height = 40f)))

        fun layout(
            a: Point,
            b: Point,
            canvas: Size,
        ): LayoutResult =
            LayoutResult(
                engineId = LayoutEngineId("test"),
                seed = 1L,
                canvas = canvas,
                nodes = mapOf(NodeId("A") to node(x = a.x, y = a.y), NodeId("B") to node(x = b.x, y = b.y)),
                edges =
                    mapOf(
                        EdgeId("r") to
                            EdgeRoute.Direct(
                                source = Point(x = a.x + 40f, y = a.y + 20f),
                                target = Point(x = b.x + 40f, y = b.y + 20f),
                            ),
                    ),
                groups = emptyMap(),
            )

        fun diagram(relationship: UmlElement) =
            KumlDiagram(
                name = "Test",
                type = DiagramType.CLASS,
                elements = listOf(UmlClass(id = "A", name = "A"), UmlClass(id = "B", name = "B"), relationship),
            )

        val dependency = UmlDependency(id = "r", clientId = "A", supplierId = "B", name = longName)

        fun viewBox(svg: String): List<Float> =
            Regex("viewBox=\"([^\"]+)\"")
                .find(svg)!!
                .groupValues[1]
                .split(' ')
                .map { it.toFloat() }

        /** Top-left corner of the drawn box of node [id]. */
        fun drawnOrigin(
            svg: String,
            id: String,
        ): Point {
            val match = Regex("<g[^>]*id=\"$id\"[^>]*transform=\"translate\\(([-0-9.]+),([-0-9.]+)\\)\"").find(svg)!!
            return Point(x = match.groupValues[1].toFloat(), y = match.groupValues[2].toFloat())
        }

        /**
         * Renders and checks every drawn label against the viewBox: the planned rectangle size, centred on the position the
         * label text was really drawn at. Returns the sides the input overflowed.
         */
        fun checkInside(
            relationship: UmlElement,
            input: LayoutResult,
        ): Set<String> {
            val diagram = diagram(relationship)
            val svg = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = input, theme = PlainTheme())
            val (minX, minY, width, height) = viewBox(svg)
            val rects =
                UmlAssociationLabelPlan
                    .planFor(diagram = diagram, layout = input, theme = PlainTheme())
                    .values
                    .flatMap { byKey -> byKey.values.map { it.rect } }
            rects.isNotEmpty() shouldBe true
            val overflowed = mutableSetOf<String>()
            for (r in rects) {
                if (r.origin.x < -padding) overflowed += "left"
                if (r.origin.y < -padding) overflowed += "top"
                if (r.origin.x + r.size.width > input.canvas.width + padding) overflowed += "right"
                if (r.origin.y + r.size.height > input.canvas.height + padding) overflowed += "bottom"
            }
            val texts =
                Regex("<text class=\"kuml-[a-z-]+\" x=\"([-0-9.]+)\" y=\"([-0-9.]+)\" text-anchor=\"middle\">\\s*([^<]*?)\\s*</text>")
                    .findAll(svg)
                    .filter { it.groupValues[3].contains("relationship name") }
                    .toList()
            texts.isNotEmpty() shouldBe true
            // The longest planned rectangle belongs to the long text.
            val size = rects.maxBy { it.size.width }.size
            for (text in texts) {
                val x = text.groupValues[1].toFloat()
                val y = text.groupValues[2].toFloat()
                x - size.width / 2f shouldBeGreaterThanOrEqual minX
                x + size.width / 2f shouldBeLessThanOrEqual minX + width + 0.01f
                y - size.height / 2f shouldBeGreaterThanOrEqual minY
                y shouldBeLessThanOrEqual minY + height
            }
            return overflowed
        }

        val vertical = layout(a = Point(x = 0f, y = 0f), b = Point(x = 0f, y = 200f), canvas = Size(width = 80f, height = 240f))
        val horizontal = layout(a = Point(x = 0f, y = 0f), b = Point(x = 200f, y = 0f), canvas = Size(width = 280f, height = 40f))

        /** The horizontal layout with the edge moved to height [y], close to or past the top or bottom of the drawing. */
        fun edgeAt(y: Float) =
            horizontal.copy(
                edges =
                    mapOf(
                        EdgeId("r") to EdgeRoute.Direct(source = Point(x = 80f, y = y), target = Point(x = 200f, y = y)),
                    ),
            )

        test("labels reaching past the drawing stay inside the viewBox on every side") {
            val sides =
                checkInside(relationship = dependency, input = vertical) +
                    checkInside(relationship = dependency, input = horizontal) +
                    checkInside(relationship = dependency, input = edgeAt(y = -40f)) +
                    checkInside(relationship = dependency, input = edgeAt(y = 60f))
            sides shouldBe setOf("left", "right", "top", "bottom")
        }

        test("an overhang to the left or top moves labels and nodes together") {
            val svg = KumlSvgRenderer.toSvg(diagram = diagram(dependency), layoutResult = horizontal, theme = PlainTheme())
            val a = drawnOrigin(svg = svg, id = "A")
            val b = drawnOrigin(svg = svg, id = "B")
            a.x shouldBeGreaterThan padding
            b.x - a.x shouldBe 200f
            b.y shouldBe a.y
        }

        test("without an overhang the viewBox is the canvas plus padding") {
            val roomy = layout(a = Point(x = 300f, y = 20f), b = Point(x = 300f, y = 220f), canvas = Size(width = 700f, height = 300f))
            val short = dependency.copy(name = "uses")
            val svg = KumlSvgRenderer.toSvg(diagram = diagram(short), layoutResult = roomy, theme = PlainTheme())
            val (_, _, width, height) = viewBox(svg)
            width shouldBe 700f + 2 * padding
            height shouldBeLessThan 300f + 2 * padding + 64f
            drawnOrigin(svg = svg, id = "A") shouldBe Point(x = 300f + padding, y = 20f + padding)
        }

        test("a long role name at the edge of an association stays inside") {
            val association =
                UmlAssociation(
                    id = "r",
                    ends = listOf(UmlAssociationEnd(typeId = "A", role = longName), UmlAssociationEnd(typeId = "B", role = longName)),
                )
            checkInside(relationship = association, input = vertical).isNotEmpty() shouldBe true
        }

        test("long role names of an object diagram link stay inside the viewBox") {
            val link =
                UmlLink(
                    id = "r",
                    associationId = "assoc",
                    sourceInstanceId = "A",
                    targetInstanceId = "B",
                    sourceRoleName = longName,
                    targetRoleName = longName,
                )

            fun instance(id: String) =
                UmlInstanceSpecification(id = id, name = id, classifierIds = listOf("C"), classifierNames = listOf("C"))
            val objects =
                KumlDiagram(
                    name = "Test",
                    type = DiagramType.OBJECT,
                    elements = listOf(instance("A"), instance("B"), link),
                )
            // Same estimate as the planner uses for small labels, so no font metrics are involved.
            val halfWidth = (longName.length * 6f + 6f) / 2f
            for (input in listOf(vertical, horizontal)) {
                val svg = KumlSvgRenderer.toSvg(diagram = objects, layoutResult = input, theme = PlainTheme())
                val (minX, minY, width, height) = viewBox(svg)
                val texts =
                    Regex("<text class=\"kuml-small\" x=\"([-0-9.]+)\" y=\"([-0-9.]+)\" text-anchor=\"middle\">\\s*([^<]*?)\\s*</text>")
                        .findAll(svg)
                        .filter { it.groupValues[3] == longName }
                        .toList()
                texts.size shouldBe 2
                for (text in texts) {
                    val x = text.groupValues[1].toFloat()
                    val y = text.groupValues[2].toFloat()
                    x - halfWidth shouldBeGreaterThanOrEqual minX
                    x + halfWidth shouldBeLessThanOrEqual minX + width + 0.01f
                    y - 10f shouldBeGreaterThanOrEqual minY
                    y shouldBeLessThanOrEqual minY + height
                }
            }
        }
    })
