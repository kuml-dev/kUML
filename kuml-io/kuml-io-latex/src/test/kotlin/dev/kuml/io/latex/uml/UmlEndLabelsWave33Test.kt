package dev.kuml.io.latex.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.latex.KumlLatexRenderer
import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.latex.note.Pdflatex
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
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

private fun box(
    x: Float,
    y: Float,
    w: Float,
) = NodeLayout(bounds = Rect(origin = Point(x = x, y = y), size = Size(width = w, height = 80f)))

/**
 * The minimal example of UML-0071 after the grid layout: Window (col 0) and Area (col 1) 40 pt apart, an open head
 * with the ownership dot at Area, role "size" and multiplicity "1" at that end.
 */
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
            canvas = Size(width = 500f, height = 160f),
            nodes = linkedMapOf(NodeId("W") to box(x = 40f, y = 40f, w = 174f), NodeId("A") to box(x = 254f, y = 40f, w = 196f)),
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

private val DIRECT_40 = EdgeRoute.Direct(source = Point(x = 214f, y = 80f), target = Point(x = 254f, y = 80f))

class UmlEndLabelsWave33Test :
    StringSpec({
        "a short association with the ownership dot keeps both end labels apart and clear of the head" {
            val tex = render(DIRECT_40)
            val role = tex.lines().single { it.contains("{size};") }
            val mult = tex.lines().single { it.contains("{1};") }
            // end (254, 80), inward to the left: 4 pt along, 6.5 pt beside the line
            role shouldContain "anchor=north east"
            role shouldContain "at (250.000pt, -86.500pt)"
            mult shouldContain "anchor=south east"
            mult shouldContain "at (250.000pt, -73.500pt)"
            (role.substringAfter(" at ") == mult.substringAfter(" at ")) shouldBe false
        }

        "a polyline route gives the same label offsets as a straight one" {
            val route =
                EdgeRoute.OrthogonalRounded(
                    source = DIRECT_40.source,
                    target = DIRECT_40.target,
                    waypoints = listOf(Point(x = 234f, y = 80f), Point(x = 234f, y = 80f)),
                    cornerRadiusPx = 8f,
                )
            val tex = render(route)
            tex shouldContain "at (250.000pt, -86.500pt)"
            tex shouldContain "at (250.000pt, -73.500pt)"
            tex shouldContain "(214.000pt, -80.000pt) -- (254.000pt, -80.000pt);"
        }

        "the example builds a PDF (skipped when TeX is not installed)".config(enabled = Pdflatex.enabled) {
            buildPdf(name = "w33-end-labels", tex = render(DIRECT_40)) shouldNotContain "Undefined control sequence"
        }
    })
