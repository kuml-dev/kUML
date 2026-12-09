package dev.kuml.io.svg.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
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
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** Qualifier boxes of association ends (UML-0051): position, shortened route, plan and render agree. Independent of fonts. */
class UmlQualifierSvgTest :
    FunSpec({
        val classes = listOf(UmlClass(id = "a", name = "Bank"), UmlClass(id = "b", name = "Person"))
        val rectRegex = Regex("""<rect[^>]*class="kuml-qualifier"[^>]*>""")
        val diamond = Regex("""<polygon[^>]*points="([-\d.]+),([-\d.]+) """)

        fun attr(
            tag: String,
            name: String,
        ): Float =
            Regex(""" $name="([-\d.]+)"""")
                .find(tag)!!
                .groupValues[1]
                .toFloat()

        fun q(
            name: String,
            type: String,
        ) = UmlProperty(id = "q-$name", name = name, type = UmlTypeRef(name = type))

        fun assoc(
            sourceQualifiers: List<UmlProperty> = emptyList(),
            targetQualifiers: List<UmlProperty> = emptyList(),
            aggregation: AggregationKind = AggregationKind.NONE,
            targetId: String = "b",
        ) = UmlAssociation(
            id = "e",
            aggregation = aggregation,
            ends =
                listOf(
                    UmlAssociationEnd(typeId = "a", qualifiers = sourceQualifiers),
                    UmlAssociationEnd(typeId = targetId, qualifiers = targetQualifiers),
                ),
        )

        fun layout(horizontal: Boolean): LayoutResult {
            val a = Rect(origin = Point(x = 40f, y = 40f), size = Size(width = 100f, height = 80f))
            val b =
                Rect(
                    origin = if (horizontal) Point(x = 340f, y = 40f) else Point(x = 40f, y = 320f),
                    size = Size(width = 100f, height = 80f),
                )
            val from = if (horizontal) Point(x = 140f, y = 80f) else Point(x = 90f, y = 120f)
            val to = if (horizontal) Point(x = 340f, y = 80f) else Point(x = 90f, y = 320f)
            return LayoutResult(
                engineId = LayoutEngineId("test"),
                seed = null,
                canvas = Size(width = 500f, height = 460f),
                nodes = mapOf(NodeId("a") to NodeLayout(bounds = a), NodeId("b") to NodeLayout(bounds = b)),
                edges = mapOf(EdgeId("e") to EdgeRoute.Direct(source = from, target = to)),
                groups = emptyMap(),
            )
        }

        fun svg(
            edge: UmlAssociation,
            horizontal: Boolean,
            name: String? = null,
        ): String {
            val out =
                KumlSvgRenderer.toSvg(
                    diagram = KumlDiagram(name = "T", type = DiagramType.CLASS, elements = classes + edge),
                    layoutResult = layout(horizontal),
                    theme = PlainTheme(),
                )
            if (name != null) SampleOutput.write(filename = "uml/qualifier-$name.svg", content = out)
            return out
        }

        test("no qualifier, no box") {
            svg(assoc(), horizontal = true) shouldNotContain "kuml-qualifier"
        }

        test("a qualifier at the target end puts the box at the source classifier, flush on its border") {
            val anchorX = diamond.find(svg(assoc(aggregation = AggregationKind.COMPOSITE), horizontal = true))!!.groupValues[1].toFloat()
            val out = svg(assoc(targetQualifiers = listOf(q("k", "Int"))), horizontal = true, name = "horizontal")
            val rect =
                rectRegex
                    .findAll(out)
                    .toList()
                    .single()
                    .value
            // "k : Int" = 7 chars: 7 * 6 + 8 = 50 wide, 13 + 4 = 17 high; starts at the node border of the source.
            attr(rect, "x") shouldBe (anchorX plusOrMinus 0.01f)
            attr(rect, "width") shouldBe (50f plusOrMinus 0.01f)
            attr(rect, "height") shouldBe (17f plusOrMinus 0.01f)
            out shouldContain "k : Int"
        }

        test("a qualifier at the source end puts the box at the target classifier") {
            val anchorX = diamond.find(svg(assoc(aggregation = AggregationKind.COMPOSITE), horizontal = true))!!.groupValues[1].toFloat()
            val out = svg(assoc(sourceQualifiers = listOf(q("k", "Int"))), horizontal = true)
            val rect =
                rectRegex
                    .findAll(out)
                    .toList()
                    .single()
                    .value
            // The target border is 200 px right of the source border; the box ends there.
            (attr(rect, "x") + attr(rect, "width")) shouldBe (anchorX + 200f plusOrMinus 0.01f)
        }

        test("two qualifiers stand below each other in one box") {
            val out =
                svg(assoc(targetQualifiers = listOf(q("a", "Int"), q("b", "String"))), horizontal = false, name = "two")
            val rects = rectRegex.findAll(out).toList()
            rects shouldHaveSize 1
            attr(rects.single().value, "height") shouldBe (30f plusOrMinus 0.01f)
            out shouldContain "a : Int"
            out shouldContain "b : String"
        }

        test("the diamond of a composition sits outside the box") {
            val plain = svg(assoc(aggregation = AggregationKind.COMPOSITE), horizontal = true)
            val qualified =
                svg(assoc(targetQualifiers = listOf(q("k", "Int")), aggregation = AggregationKind.COMPOSITE), horizontal = true)
            val tipPlain = diamond.find(plain)!!.groupValues[1].toFloat()
            val tipQualified = diamond.find(qualified)!!.groupValues[1].toFloat()
            // vertical box of the qualified vertical layout would move along y; here the layout is horizontal: moved by the box width
            (tipQualified - tipPlain) shouldBe (50f plusOrMinus 0.5f)
        }

        test("vertical route: the box depth is its height") {
            val plain = svg(assoc(aggregation = AggregationKind.COMPOSITE), horizontal = false)
            val qualified =
                svg(assoc(targetQualifiers = listOf(q("k", "Int")), aggregation = AggregationKind.COMPOSITE), horizontal = false)
            val ya = Regex("""<polygon[^>]*points="[-\d.]+,([-\d.]+) """)
            (ya.find(qualified)!!.groupValues[1].toFloat() - ya.find(plain)!!.groupValues[1].toFloat()) shouldBe (17f plusOrMinus 0.5f)
        }
    })
