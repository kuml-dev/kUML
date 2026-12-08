package dev.kuml.layout.bridge

import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.GeneralizationSetGeometry.SetMark
import dev.kuml.layout.bridge.GeneralizationSetGeometry.TextAnchor
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlGeneralizationSet
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

/** The marks of generalization sets (UML-0068): geometry only, the same for SVG and LaTeX. */
class GeneralizationSetGeometryTest :
    FunSpec(body = {
        val canvas = Rect(origin = Point(x = -16f, y = -16f), size = Size(width = 632f, height = 332f))
        val members = listOf("A", "B", "C").map { UmlGeneralization(id = "g$it", specificId = it, generalId = "D") }
        val elements = (members + UmlClass(id = "D", name = "D")).associateBy { it.id }

        fun layout(
            set: UmlGeneralizationSet,
            routes: Map<String, EdgeRoute>,
            shared: Boolean,
        ): GeneralizationSetGeometry.SetLayout {
            val plan =
                GeneralizationSetGeometry.plan(sets = listOf(set), elements = elements, routes = routes, diagramMergeEdges = shared)
            return GeneralizationSetGeometry.layout(plan = plan, nodeRects = emptyList(), placedLabelRects = emptyList(), canvas = canvas)
        }

        val fan =
            mapOf(
                "gA" to EdgeRoute.Direct(source = Point(x = 50f, y = 200f), target = Point(x = 220f, y = 60f)),
                "gB" to EdgeRoute.Direct(source = Point(x = 250f, y = 200f), target = Point(x = 250f, y = 60f)),
                "gC" to EdgeRoute.Direct(source = Point(x = 450f, y = 200f), target = Point(x = 280f, y = 60f)),
            )
        val bus =
            mapOf(
                "gA" to
                    EdgeRoute.OrthogonalRounded(
                        source = Point(x = 50f, y = 200f),
                        target = Point(x = 250f, y = 60f),
                        waypoints = listOf(Point(x = 50f, y = 130f), Point(x = 250f, y = 130f)),
                        cornerRadiusPx = 0f,
                    ),
                "gB" to EdgeRoute.Direct(source = Point(x = 250f, y = 200f), target = Point(x = 250f, y = 60f)),
                "gC" to
                    EdgeRoute.OrthogonalRounded(
                        source = Point(x = 450f, y = 200f),
                        target = Point(x = 250f, y = 60f),
                        waypoints = listOf(Point(x = 450f, y = 130f), Point(x = 250f, y = 130f)),
                        cornerRadiusPx = 0f,
                    ),
            )
        val set = UmlGeneralizationSet(id = "s", name = "kind", isDisjoint = true, generalizationIds = listOf("gA", "gB", "gC"))

        test("separate arrowheads: a cross line through three stops with an overhang, then the label") {
            val marks = layout(set = set, routes = fan, shared = false).sets.single().marks
            val line = marks.filterIsInstance<SetMark.CrossLine>().single()
            line.setId shouldBe "s"
            line.points.size shouldBe 5
            val label = marks.filterIsInstance<SetMark.Label>().single()
            label.lines shouldContainExactly listOf("{incomplete, disjoint}", "kind")
            label.anchor shouldBe TextAnchor.MIDDLE
            marks.indexOf(line) shouldBe 0
        }

        test("one common end point: one shared head at the tip, drawn before the label") {
            val marks = layout(set = set, routes = bus, shared = true).sets.single().marks
            val head = marks.first().shouldBeInstanceOf<SetMark.SharedHead>()
            head.tip shouldBe Point(x = 250f, y = 60f)
            head.base shouldBe Point(x = 250f, y = 72f)
            head.from shouldBe Point(x = 250f, y = 130f)
            marks.last().shouldBeInstanceOf<SetMark.Label>()
            GeneralizationSetGeometry.suppressedArrowheads(
                GeneralizationSetGeometry.plan(sets = listOf(set), elements = elements, routes = bus, diagramMergeEdges = true),
            ) shouldBe setOf("gA", "gB", "gC")
        }

        test("a set with a single member puts the label at its own leg with the anchor that keeps the gap") {
            val single = set.copy(generalizationIds = listOf("gB"))
            val label =
                layout(set = single, routes = fan, shared = false)
                    .sets
                    .single()
                    .marks
                    .filterIsInstance<SetMark.Label>()
                    .single()
            // A vertical leg: the text starts (right of the leg) or ends (left of it) at the gap, never in the middle.
            (label.anchor == TextAnchor.START || label.anchor == TextAnchor.END) shouldBe true
        }

        test("a generalization label outside a set is a standalone label without a set") {
            val labelled =
                members[0].copy(
                    metadata =
                        mapOf(
                            dev.kuml.core.model.layout.LayoutMetaKeys.GENERALIZATION_LABEL to
                                dev.kuml.core.model.KumlMetaValue
                                    .Text(value = "is a"),
                        ),
                )
            val plan =
                GeneralizationSetGeometry.plan(
                    sets = emptyList(),
                    elements = mapOf("gA" to labelled, "D" to UmlClass(id = "D", name = "D")),
                    routes = fan,
                    diagramMergeEdges = false,
                )
            val result =
                GeneralizationSetGeometry.layout(
                    plan = plan,
                    nodeRects = emptyList(),
                    placedLabelRects = emptyList(),
                    canvas = canvas,
                )
            result.sets shouldBe emptyList()
            val label = result.standalone.single()
            label.setId shouldBe null
            label.lines shouldContainExactly listOf("is a")
        }

        test("a placed label keeps clear of the label placed before it") {
            val two =
                GeneralizationSetGeometry.layout(
                    plan =
                        GeneralizationSetGeometry.plan(
                            sets = listOf(set.copy(id = "s1"), set.copy(id = "s2")),
                            elements = elements,
                            routes = fan,
                            diagramMergeEdges = false,
                        ),
                    nodeRects = emptyList(),
                    placedLabelRects = emptyList(),
                    canvas = canvas,
                )
            val rects =
                two.sets
                    .flatMap { it.marks }
                    .filterIsInstance<SetMark.Label>()
                    .map { it.rect }
            for ((i, a) in rects.withIndex()) {
                for (b in rects.drop(i + 1)) {
                    val apart =
                        a.origin.x + a.size.width <= b.origin.x ||
                            b.origin.x + b.size.width <= a.origin.x ||
                            a.origin.y + a.size.height <= b.origin.y ||
                            b.origin.y + b.size.height <= a.origin.y
                    apart shouldBe true
                }
            }
        }
    })
