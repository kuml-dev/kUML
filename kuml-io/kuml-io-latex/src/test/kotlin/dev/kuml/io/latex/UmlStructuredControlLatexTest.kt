package dev.kuml.io.latex

import dev.kuml.io.latex.uml.UmlActivityFrameLatex
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry as Geo

/** Wave D7: section dividers, labels, badges and frame pins of a control node in the TikZ output. */
class UmlStructuredControlLatexTest :
    FunSpec(body = {
        val rect = Rect(origin = Point(x = 40f, y = 50f), size = Size(width = 300f, height = 200f))

        fun band(control: Geo.ControlDetails?) =
            Geo.StructuredBand(
                id = "L",
                name = "Loop",
                rect = rect,
                headerHeight = Geo.STRUCT_HEAD,
                keyword = "«loop» {test first}",
                control = control,
            )

        fun details(
            out: StringBuilder,
            control: Geo.ControlDetails?,
        ): String {
            val b = band(control)
            val plan = Geo.Plan(activity = UmlActivity(id = "A", name = "A"), frame = rect, extraLine = null, structured = listOf(b))
            UmlActivityFrameLatex.appendControlDetails(plan = plan, options = LatexRenderOptions.DEFAULT, out = out)
            return out.toString()
        }

        val control =
            Geo.ControlDetails(
                kind = UmlActivityNodeKind.LOOP_NODE,
                varsLine = "vars: n & m",
                lines = listOf(Geo.ControlLine(from = Point(x = 40f, y = 120f), to = Point(x = 340f, y = 120f), strokeWidth = 1f)),
                labels = listOf(Geo.ControlLabel(origin = Point(x = 48f, y = 131f), text = "test_1", title = "Loop test")),
                badges = listOf(Geo.ControlBadge(childId = "x", ordinal = 2, center = Point(x = 60f, y = 140f), title = "Step 2 of 3")),
                pins = emptyList(),
            )

        test("a node without control details writes nothing") {
            details(StringBuilder(), null) shouldBe ""
        }

        test("dividers are solid lines, labels are escaped italics, badges are circles with their ordinal") {
            val out = details(StringBuilder(), control)
            out shouldContain
                "\\draw[draw={rgb,255:red,85;green,85;blue,85}, line width=0.750pt] (40.000pt, -120.000pt) -- (340.000pt, -120.000pt);"
            out shouldContain "\\itshape"
            out shouldContain "test\\_1"
            out shouldContain "vars: n \\& m"
            out shouldContain "\\node[circle, draw="
            out shouldContain "{2};"
            out shouldNotContain "dash"
        }
    })
