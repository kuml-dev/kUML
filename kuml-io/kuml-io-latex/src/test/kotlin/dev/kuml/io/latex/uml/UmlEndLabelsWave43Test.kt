package dev.kuml.io.latex.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.latex.KumlLatexRenderer
import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.latex.note.Pdflatex
import dev.kuml.io.latex.uml.UmlEdgeLatexRenderer.UmlLineEnd
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Wave 43 (UML-0071, remainder): the end labels of an association with the ownership dot at an open head, checked
 * for horizontal, vertical and slanted end segments through the whole LaTeX pipeline. Coordinates and anchors only,
 * no font- or pixel-dependent comparison. The slanted routes cannot come out of ELK or the grid layout, hence the
 * fixed [EdgeRoute]s.
 */
private const val TOL = 0.01f

private fun box(
    x: Float,
    y: Float,
) = NodeLayout(bounds = Rect(origin = Point(x = x, y = y), size = Size(width = 60f, height = 30f)))

private fun render(route: EdgeRoute): String {
    val assoc =
        UmlAssociation(
            id = "a",
            ends =
                listOf(
                    UmlAssociationEnd(typeId = "W", navigable = false),
                    UmlAssociationEnd(
                        typeId = "A",
                        role = "size",
                        multiplicity = Multiplicity(),
                        multiplicityExplicit = true,
                        navigable = true,
                        ownedByClassifier = true,
                    ),
                ),
        )
    val layout =
        LayoutResult(
            engineId = LayoutEngineId("test"),
            seed = 1L,
            canvas = Size(width = 600f, height = 600f),
            nodes = linkedMapOf(NodeId("W") to box(x = 0f, y = 0f), NodeId("A") to box(x = 500f, y = 500f)),
            edges = linkedMapOf(EdgeId("a") to route),
            groups = emptyMap(),
        )
    return KumlLatexRenderer.toLatex(
        diagram =
            KumlDiagram(
                name = "X",
                type = DiagramType.CLASS,
                elements = listOf(UmlClass(id = "W", name = "Window"), UmlClass(id = "A", name = "Area"), assoc),
            ),
        layoutResult = layout,
        options = LatexRenderOptions(standalone = true),
    )
}

private fun direct(
    sx: Float,
    sy: Float,
    tx: Float,
    ty: Float,
) = EdgeRoute.Direct(source = Point(x = sx, y = sy), target = Point(x = tx, y = ty))

/** A label node as emitted: anchor and position in layout coordinates (y pointing down). */
private data class Spot(
    val anchor: String,
    val x: Float,
    val y: Float,
)

private val NODE = Regex("""\\node\[anchor=([a-z ]+), [^\]]*\] at \((-?[\d.]+)pt, (-?[\d.]+)pt\) \{(.*?)\};""")

private fun spot(
    tex: String,
    text: String,
): Spot {
    val m = tex.lines().mapNotNull { NODE.find(it) }.single { it.groupValues[4] == text }
    return Spot(anchor = m.groupValues[1], x = m.groupValues[2].toFloat(), y = -m.groupValues[3].toFloat())
}

/** Perpendicular distance of [s] from the line through [p] with unit direction ([ux], [uy]), signed (left of the direction positive). */
private fun side(
    s: Spot,
    p: Point,
    ux: Float,
    uy: Float,
): Float = (s.x - p.x) * -uy + (s.y - p.y) * ux

private fun along(
    s: Spot,
    p: Point,
    ux: Float,
    uy: Float,
): Float = (s.x - p.x) * ux + (s.y - p.y) * uy

class UmlEndLabelsWave43Test :
    StringSpec({
        "horizontal approach: the tip at (254, -80) puts the labels 6.5 pt beside the line" {
            val tex = render(direct(sx = 214f, sy = 80f, tx = 254f, ty = 80f))
            val mult = tex.lines().single { it.contains("{1};") }
            val role = tex.lines().single { it.contains("{size};") }
            mult shouldContain "anchor=south east"
            mult shouldContain "at (250.000pt, -73.500pt)"
            role shouldContain "anchor=north east"
            role shouldContain "at (250.000pt, -86.500pt)"
            val draw = tex.lines().single { it.contains("(254.000pt, -80.000pt)") && it.contains("\\draw") }
            draw shouldContain "(214.000pt, -80.000pt) -- (254.000pt, -80.000pt);"
            draw shouldNotContain "rounded corners"
        }

        "vertical approach: the tip at (114, -231) puts the labels 6.5 pt beside the line" {
            val tex = render(direct(sx = 114f, sy = 191f, tx = 114f, ty = 231f))
            val mult = tex.lines().single { it.contains("{1};") }
            val role = tex.lines().single { it.contains("{size};") }
            mult shouldContain "anchor=south east"
            mult shouldContain "at (107.500pt, -227.000pt)"
            role shouldContain "anchor=south west"
            role shouldContain "at (120.500pt, -227.000pt)"
        }

        "axis-parallel ends in all four directions: 6.5 pt beside the line, on opposite sides, clear of the 5 pt half-width" {
            val halfTip = UmlEdgeLatexRenderer.endHalfWidth(end = UmlLineEnd.OPEN_HEAD, owned = true)
            listOf(
                direct(sx = 214f, sy = 80f, tx = 254f, ty = 80f),
                direct(sx = 294f, sy = 80f, tx = 254f, ty = 80f),
                direct(sx = 114f, sy = 191f, tx = 114f, ty = 231f),
                direct(sx = 114f, sy = 271f, tx = 114f, ty = 231f),
            ).forEach { route ->
                val tex = render(route)
                val dx = route.source.x - route.target.x
                val dy = route.source.y - route.target.y
                val len = sqrt(dx * dx + dy * dy)
                val ux = dx / len
                val uy = dy / len
                val mult = side(s = spot(tex = tex, text = "1"), p = route.target, ux = ux, uy = uy)
                val role = side(s = spot(tex = tex, text = "size"), p = route.target, ux = ux, uy = uy)
                abs(mult) shouldBe (6.5f plusOrMinus TOL)
                abs(role) shouldBe (6.5f plusOrMinus TOL)
                abs(mult) shouldBeGreaterThanOrEqual halfTip
                (mult * role) shouldBeLessThan 0f
            }
        }

        "slanted ends: both labels beyond the tip, 6.5 pt beside the line, multiplicity above, anchors opposite the normal" {
            val tip = UmlEdgeLatexRenderer.endLength(end = UmlLineEnd.OPEN_HEAD, owned = true)
            listOf(
                direct(sx = 0f, sy = 300f, tx = 100f, ty = 200f),
                direct(sx = 100f, sy = 300f, tx = 0f, ty = 200f),
                direct(sx = 0f, sy = 200f, tx = 100f, ty = 300f),
                direct(sx = 100f, sy = 200f, tx = 0f, ty = 300f),
                direct(sx = 0f, sy = 200f, tx = 100f, ty = 240f),
            ).forEach { route ->
                val tex = render(route)
                val dx = route.source.x - route.target.x
                val dy = route.source.y - route.target.y
                val len = sqrt(dx * dx + dy * dy)
                val ux = dx / len
                val uy = dy / len
                val mult = spot(tex = tex, text = "1")
                val role = spot(tex = tex, text = "size")
                val multSide = side(s = mult, p = route.target, ux = ux, uy = uy)
                val roleSide = side(s = role, p = route.target, ux = ux, uy = uy)
                abs(multSide) shouldBe (6.5f plusOrMinus TOL)
                abs(roleSide) shouldBe (6.5f plusOrMinus TOL)
                (multSide * roleSide) shouldBeLessThan 0f
                // both labels start beyond the tip plus the gap: the base point (their midpoint) lies at tip + 3 along the line
                along(s = mult, p = route.target, ux = ux, uy = uy) shouldBe ((tip + 3f) plusOrMinus TOL)
                along(s = role, p = route.target, ux = ux, uy = uy) shouldBe ((tip + 3f) plusOrMinus TOL)
                (mult.y < role.y) shouldBe true
                // the anchor lies on the side of the node facing the line: opposite to the direction base -> label
                val baseX = (mult.x + role.x) / 2f
                val baseY = (mult.y + role.y) / 2f
                UmlEdgeLabelLatexRenderer.oppositeAnchor(nx = (mult.x - baseX) / 6.5f, ny = (mult.y - baseY) / 6.5f) shouldBe mult.anchor
                UmlEdgeLabelLatexRenderer.oppositeAnchor(nx = (role.x - baseX) / 6.5f, ny = (role.y - baseY) / 6.5f) shouldBe role.anchor
            }
        }

        "the label offsets do not depend on the length of the segment" {
            val short = render(direct(sx = 214f, sy = 80f, tx = 254f, ty = 80f))
            val long = render(direct(sx = 54f, sy = 80f, tx = 254f, ty = 80f))
            spot(tex = short, text = "1") shouldBe spot(tex = long, text = "1")
            spot(tex = short, text = "size") shouldBe spot(tex = long, text = "size")
        }

        "slanted route builds a PDF (skipped when TeX is not installed)".config(enabled = Pdflatex.enabled) {
            buildPdf(name = "w43-slanted-end-labels", tex = render(direct(sx = 0f, sy = 300f, tx = 100f, ty = 200f))) shouldNotContain
                "Undefined control sequence"
        }
    })
