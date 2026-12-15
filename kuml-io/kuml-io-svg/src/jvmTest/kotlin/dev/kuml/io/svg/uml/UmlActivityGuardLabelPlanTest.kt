package dev.kuml.io.svg.uml

import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlActivityEdge
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Wave 78: a guard whose usual spot is blocked is planned clear of foreign edges, nodes and other guards. */
class UmlActivityGuardLabelPlanTest :
    FunSpec({
        timeout = 30_000L

        val long = "order total exceeds the configured approval limit"

        fun edge(
            id: String,
            guard: String?,
        ) = UmlActivityEdge(id = id, sourceId = "s$id", targetId = "t$id", guard = guard)

        fun line(
            x0: Float,
            y0: Float,
            x1: Float,
            y1: Float,
        ): EdgeRoute = EdgeRoute.Direct(source = Point(x = x0, y = y0), target = Point(x = x1, y = y1))

        fun plan(
            routes: Map<String, EdgeRoute>,
            elements: List<UmlActivityEdge>,
            nodes: Map<String, Rect> = emptyMap(),
        ) = UmlAssociationLabelPlan.compute(
            routes = routes,
            nodes = nodes,
            elements = elements.associateBy { it.id },
            theme = PlainTheme(),
        )

        fun hits(
            a: Point,
            b: Point,
            r: Rect,
        ): Boolean {
            // axis-parallel segments only
            val x0 = minOf(a.x, b.x)
            val x1 = maxOf(a.x, b.x)
            val y0 = minOf(a.y, b.y)
            val y1 = maxOf(a.y, b.y)
            return x0 < r.origin.x + r.size.width && x1 > r.origin.x && y0 < r.origin.y + r.size.height && y1 > r.origin.y
        }

        fun overlaps(
            a: Rect,
            b: Rect,
        ) = hits(a = a.origin, b = Point(x = a.origin.x + a.size.width, y = a.origin.y + a.size.height), r = b)

        test("a long guard on a blocked spot is planned clear of the foreign edge and the node") {
            val routes = mapOf("e1" to line(0f, 100f, 400f, 100f), "e2" to line(200f, 40f, 200f, 160f))
            val node = Rect(origin = Point(x = 420f, y = 80f), size = Size(width = 100f, height = 40f))
            val placed = plan(routes = routes, elements = listOf(edge("e1", long), edge("e2", null)), nodes = mapOf("n" to node))
            val label = placed.getValue("e1").getValue(UmlLabelKeys.CENTER)
            label.onLine shouldBe false
            hits(a = Point(x = 200f, y = 40f), b = Point(x = 200f, y = 160f), r = label.rect) shouldBe false
            overlaps(a = label.rect, b = node) shouldBe false
        }

        test("a short guard whose usual spot is free gets no plan entry") {
            val routes = mapOf("e1" to line(0f, 100f, 400f, 100f))
            plan(routes = routes, elements = listOf(edge("e1", "ok"))) shouldBe emptyMap()
        }

        test("two guards whose usual spots collide are planned without overlap") {
            val routes = mapOf("e1" to line(0f, 100f, 300f, 100f), "e2" to line(0f, 106f, 300f, 106f))
            val placed = plan(routes = routes, elements = listOf(edge("e1", "first guard"), edge("e2", "second guard")))
            val a = placed.getValue("e1").getValue(UmlLabelKeys.CENTER).rect
            val b = placed.getValue("e2").getValue(UmlLabelKeys.CENTER).rect
            overlaps(a = a, b = b) shouldBe false
        }

        test("wrapping never drops a character") {
            val text = "[$long and some more words that make it long]"
            val lines = UmlAssociationLabelPlan.wrapGuard(text)
            lines.joinToString(" ") shouldBe text
        }

        test("two runs give the same plan") {
            val routes = mapOf("e1" to line(0f, 100f, 400f, 100f), "e2" to line(200f, 40f, 200f, 160f))
            val els = listOf(edge("e1", long), edge("e2", null))
            plan(routes = routes, elements = els) shouldBe plan(routes = routes, elements = els)
        }
    })
