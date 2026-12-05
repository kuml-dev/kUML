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
import dev.kuml.uml.AggregationKind
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe
import kotlin.math.hypot

private val CIRCLE = Regex("""<circle[^>]*class="kuml-assoc-owned-end"[^>]*>""")
private val DIAMOND_TIP = Regex("""<polygon[^>]*points="([-\d.]+),([-\d.]+) """)
private val OPEN_ARROW = Regex("""d="M [-\d.]+,[-\d.]+ L ([-\d.]+),([-\d.]+) L [-\d.]+,[-\d.]+"""")

private fun attr(
    tag: String,
    name: String,
): Float =
    Regex(""" $name="([-\d.]+)"""")
        .find(tag)!!
        .groupValues[1]
        .toFloat()

private fun dots(svg: String): List<Point> =
    CIRCLE
        .findAll(svg)
        .map {
            Point(x = attr(tag = it.value, name = "cx"), y = attr(tag = it.value, name = "cy"))
        }.toList()

private fun points(m: MatchResult): Point = Point(x = m.groupValues[1].toFloat(), y = m.groupValues[2].toFloat())

private fun distance(
    a: Point,
    b: Point,
): Float = hypot(a.x - b.x, a.y - b.y)

/** Geometry of the association-end ownership dot (UML-0015); independent of fonts. */
class UmlOwnedEndDotSvgTest :
    FunSpec({
        val classes = listOf(UmlClass(id = "a", name = "A"), UmlClass(id = "b", name = "B"))

        fun end(
            type: String,
            owned: Boolean,
            navigable: Boolean = true,
        ) = UmlAssociationEnd(
            typeId = type,
            role = "role$type",
            multiplicity = Multiplicity(lower = 0, upper = null),
            navigable = navigable,
            ownedByClassifier = owned,
        )

        fun assoc(
            sourceOwned: Boolean,
            targetOwned: Boolean,
            aggregation: AggregationKind = AggregationKind.NONE,
            sourceNavigable: Boolean = true,
            targetNavigable: Boolean = true,
            id: String = "e",
            target: String = "b",
        ) = UmlAssociation(
            id = id,
            aggregation = aggregation,
            ends = listOf(end("a", sourceOwned, sourceNavigable), end(target, targetOwned, targetNavigable)),
        )

        fun layout(
            horizontal: Boolean,
            vararg ids: String,
        ): Pair<LayoutResult, Pair<Point, Point>> {
            val a = Rect(origin = Point(x = 40f, y = 40f), size = Size(width = 100f, height = 80f))
            val b =
                Rect(
                    origin = if (horizontal) Point(x = 340f, y = 40f) else Point(x = 40f, y = 320f),
                    size = Size(width = 100f, height = 80f),
                )
            val from = if (horizontal) Point(x = 140f, y = 80f) else Point(x = 90f, y = 120f)
            val to = if (horizontal) Point(x = 340f, y = 80f) else Point(x = 90f, y = 320f)
            val result =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = null,
                    canvas = Size(width = 500f, height = 460f),
                    nodes = mapOf(NodeId("a") to NodeLayout(bounds = a), NodeId("b") to NodeLayout(bounds = b)),
                    edges = ids.associate { EdgeId(it) to EdgeRoute.Direct(source = from, target = to) },
                    groups = emptyMap(),
                )
            return result to (from to to)
        }

        fun diagram(vararg edges: KumlElement) = KumlDiagram(name = "T", type = DiagramType.CLASS, elements = classes + edges)

        fun svg(
            edge: KumlElement,
            horizontal: Boolean = false,
        ): String =
            KumlSvgRenderer.toSvg(
                diagram = diagram(edge),
                layoutResult = layout(horizontal, edge.id).first,
                theme = PlainTheme(),
            )

        /** The drawn positions of the source and target node-border points (canvas padding applied). */
        fun ends(horizontal: Boolean): Pair<Point, Point> {
            val reference = svg(assoc(false, false, AggregationKind.COMPOSITE), horizontal)
            val tip = points(DIAMOND_TIP.find(reference)!!)
            val (from, to) = layout(horizontal, "e").second
            return tip to Point(x = to.x + tip.x - from.x, y = to.y + tip.y - from.y)
        }

        test("no dot without a flag, one or two with flags") {
            dots(svg(assoc(false, false))) shouldHaveSize 0
            dots(svg(assoc(true, false))) shouldHaveSize 1
            dots(svg(assoc(false, true))) shouldHaveSize 1
            dots(svg(assoc(true, true))) shouldHaveSize 2
        }

        for (horizontal in listOf(true, false)) {
            val name = if (horizontal) "horizontal" else "vertical"
            test("the dot touches the border of its own end, $name") {
                val (source, target) = ends(horizontal)
                val drawn = dots(svg(assoc(true, true), horizontal))
                distance(a = drawn[0], b = source) shouldBe (3f plusOrMinus 0.5f)
                distance(a = drawn[1], b = target) shouldBe (3f plusOrMinus 0.5f)
            }

            test("behind a diamond the dot sits at 21 and the source arrow moves to 24, $name") {
                val (source, _) = ends(horizontal)
                val out = svg(assoc(true, false, AggregationKind.COMPOSITE, targetNavigable = false), horizontal)
                distance(a = dots(out).single(), b = source) shouldBe (21f plusOrMinus 0.5f)
                distance(a = points(OPEN_ARROW.find(out)!!), b = source) shouldBe (24f plusOrMinus 0.5f)
                // line, arrow, diamond, dot
                val order = listOf("kuml-edge", "<path d=\"M", "<polygon", "kuml-assoc-owned-end").map { out.indexOf(it) }
                (order[2] < order[3]) shouldBe true
            }

            test("the target arrow moves back by 8 behind a target dot, $name") {
                val (_, target) = ends(horizontal)
                val out = svg(assoc(false, true, sourceNavigable = false), horizontal)
                distance(a = points(OPEN_ARROW.find(out)!!), b = target) shouldBe (8f plusOrMinus 0.5f)
            }
        }

        test("an association class draws the dot too") {
            val ac =
                UmlAssociationClass(
                    id = "e",
                    name = "Link",
                    ends = listOf(end("a", true), end("b", false)),
                )
            dots(svg(ac)) shouldHaveSize 1
        }

        test("a self-association draws both dots") {
            dots(svg(assoc(true, true, target = "a"))) shouldHaveSize 2
        }

        test("parallel edges each keep their own dot") {
            val first = assoc(true, false, id = "e1")
            val second = assoc(true, false, id = "e2")
            val out =
                KumlSvgRenderer.toSvg(
                    diagram = diagram(first, second),
                    layoutResult = layout(false, "e1", "e2").first,
                    theme = PlainTheme(),
                )
            dots(out) shouldHaveSize 2
        }

        test("no planned label rectangle covers a dot") {
            for (horizontal in listOf(true, false)) {
                for (aggregation in listOf(AggregationKind.NONE, AggregationKind.COMPOSITE)) {
                    val edge = assoc(true, true, aggregation)
                    val result = layout(horizontal, "e").first
                    val plan = UmlAssociationLabelPlan.planFor(diagram = diagram(edge), layout = result, theme = PlainTheme())
                    val (from, to) = layout(horizontal, "e").second
                    val ux = (to.x - from.x) / distance(a = from, b = to)
                    val uy = (to.y - from.y) / distance(a = from, b = to)
                    val s = if (aggregation == AggregationKind.NONE) 3f else 21f
                    val centres =
                        listOf(
                            Point(x = from.x + ux * s, y = from.y + uy * s),
                            Point(x = to.x - ux * 3f, y = to.y - uy * 3f),
                        )
                    for (label in plan.getValue("e").values) {
                        val r = label.rect
                        for (c in centres) {
                            val hit =
                                r.origin.x < c.x + 3f &&
                                    c.x - 3f < r.origin.x + r.size.width &&
                                    r.origin.y < c.y + 3f &&
                                    c.y - 3f < r.origin.y + r.size.height
                            hit.shouldBeFalse()
                        }
                    }
                }
            }
        }

        test("an explicit false draws exactly what an unset flag draws") {
            val unset =
                UmlAssociation(
                    id = "e",
                    ends = listOf(UmlAssociationEnd(typeId = "a"), UmlAssociationEnd(typeId = "b")),
                )
            val explicit = unset.copy(ends = unset.ends.map { it.copy(ownedByClassifier = false) })
            svg(explicit) shouldBe svg(unset)
        }
    })
