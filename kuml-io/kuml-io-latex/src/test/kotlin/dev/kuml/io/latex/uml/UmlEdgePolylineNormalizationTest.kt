package dev.kuml.io.latex.uml

import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.latex.normalizePolyline
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.Point
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

private fun p(
    x: Float,
    y: Float,
) = Point(x = x, y = y)

private fun draw(
    route: EdgeRoute,
    startMark: Float = 0f,
    endMark: Float = 0f,
): String {
    val out = StringBuilder()
    UmlEdgeLatexRenderer.render(
        route = route,
        style = UmlEdgeLatexRenderer.Style.ASSOCIATION,
        options = LatexRenderOptions(),
        out = out,
        startMarkLenPt = startMark,
        endMarkLenPt = endMark,
    )
    return out.toString().trim()
}

/** UML-0071: a duplicated or collinear point must not make `rounded corners` bend the line or the arrow tip. */
class UmlEdgePolylineNormalizationTest :
    StringSpec({
        "normalizePolyline drops duplicate and collinear inner points and keeps both ends" {
            val pts =
                listOf(
                    p(x = 0f, y = 0f),
                    p(x = 100f, y = 0f),
                    p(x = 100.2f, y = 0f),
                    p(x = 150f, y = 0f),
                    p(x = 150f, y = 80f),
                    p(x = 150f, y = 80f),
                )
            normalizePolyline(pts = pts) shouldBe listOf(p(x = 0f, y = 0f), p(x = 150f, y = 0f), p(x = 150f, y = 80f))
        }

        "normalizePolyline leaves a genuine corner path alone" {
            val pts = listOf(p(x = 0f, y = 0f), p(x = 0f, y = 40f), p(x = 60f, y = 40f), p(x = 60f, y = 90f))
            normalizePolyline(pts = pts) shouldBe pts
        }

        "normalizePolyline keeps a start and end point even when they coincide with inner points" {
            normalizePolyline(pts = listOf(p(x = 0f, y = 0f), p(x = 0f, y = 0.1f), p(x = 0f, y = 0.2f))) shouldBe
                listOf(p(x = 0f, y = 0f), p(x = 0f, y = 0.2f))
        }

        "a straight line with a duplicated waypoint becomes a plain two point draw without rounded corners" {
            val route =
                EdgeRoute.OrthogonalRounded(
                    source = p(x = 0f, y = 0f),
                    target = p(x = 300f, y = 0f),
                    waypoints = listOf(p(x = 234f, y = 0f), p(x = 234f, y = 0f)),
                    cornerRadiusPx = 8f,
                )
            val tex = draw(route = route)
            tex shouldContain "(0.000pt, -0.000pt) -- (300.000pt, -0.000pt);"
            tex shouldNotContain "rounded corners"
            // No coordinate appears twice in the path.
            Regex("""\(-?\d+\.\d+pt, -?\d+\.\d+pt\)""")
                .findAll(tex)
                .map { it.value }
                .toList()
                .let { it.size shouldBe it.toSet().size }
        }

        "the radius is limited so that it never reaches into the tip on the last segment" {
            val pts = listOf(p(x = 0f, y = 0f), p(x = 0f, y = 100f), p(x = 30f, y = 100f))
            // last segment 30 pt, owned open head 20 pt: 30 - 20 - 1 = 9, below the requested 12
            UmlEdgeLatexRenderer.effectiveCornerRadius(pts = pts, requested = 12f, startMarkLenPt = 0f, endMarkLenPt = 20f) shouldBe 9f
            UmlEdgeLatexRenderer.effectiveCornerRadius(pts = pts, requested = 8f, startMarkLenPt = 0f, endMarkLenPt = 0f) shouldBe 8f
        }

        "no rounding is emitted when the last segment is no longer than the tip" {
            val route =
                EdgeRoute.OrthogonalRounded(
                    source = p(x = 0f, y = 0f),
                    target = p(x = 15f, y = 100f),
                    waypoints = listOf(p(x = 0f, y = 100f)),
                    cornerRadiusPx = 8f,
                )
            draw(route = route, endMark = 20f) shouldNotContain "rounded corners"
            draw(route = route) shouldContain "rounded corners=7.500pt"
        }

        "role and multiplicity of an owned end use different anchors at the cleared anchor point" {
            val labels = UmlEdgeLabels(targetRole = "size", targetMultiplicity = "1")
            val out = StringBuilder()
            UmlEdgeLabelLatexRenderer.render(
                labels = labels,
                route = EdgeRoute.Direct(source = p(x = 0f, y = 0f), target = p(x = 0f, y = 100f)),
                options = LatexRenderOptions(),
                out = out,
                targetEnd = UmlEdgeLatexRenderer.UmlLineEnd.OPEN_HEAD,
                targetOwned = true,
            )
            val lines = out.lines().filter { it.contains("\\node") }
            lines.size shouldBe 2
            val anchors = lines.map { Regex("anchor=([a-z ]+),").find(it)!!.groupValues[1] }
            (anchors[0] == anchors[1]) shouldBe false
            // UML-0071: half the head width (5 pt) + 3 pt gap - 1.5 pt inner sep = 6.5 pt beside the line, 4 pt along it
            lines[0] shouldContain "at (6.500pt, -96.000pt)"
            lines[1] shouldContain "at (-6.500pt, -96.000pt)"
        }
    })
