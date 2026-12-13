package dev.kuml.io.latex

import dev.kuml.io.latex.uml.UmlActivityFrameLatex
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.UmlActivity
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry as Geo

/** UML-0094: the header text of a structured node in the TikZ output (anchor, alignment, knockout). */
class UmlStructuredHeaderLatexTest :
    FunSpec(body = {
        val base =
            Geo.StructuredBand(
                id = "s",
                name = "Order",
                rect = Rect(origin = Point(x = 40f, y = 50f), size = Size(width = 200f, height = 120f)),
                headerHeight = Geo.STRUCT_HEAD,
            )

        fun header(band: Geo.StructuredBand): String {
            val out = StringBuilder()
            val plan =
                Geo.Plan(
                    activity = UmlActivity(id = "A", name = "A"),
                    frame = band.rect,
                    extraLine = null,
                    structured = listOf(band),
                )
            UmlActivityFrameLatex.appendClusterHeaders(plan = plan, options = LatexRenderOptions.DEFAULT, out = out)
            return out.toString()
        }

        test("centred text keeps the output of wave 55") {
            val out = header(base)
            out shouldContain "\\node[anchor=north, align=center, inner sep=0pt, font=\\sffamily\\scriptsize] at (140.000pt, -53.000pt)"
            out shouldContain
                "\\node[anchor=north, align=center, inner sep=0pt, font=\\sffamily\\small\\bfseries] at (140.000pt, -66.000pt)"
            out shouldNotContain "\\fill"
        }

        test("START anchors north west, END north east, both lines alike") {
            val start = header(base.copy(labelAlign = Geo.HeaderAlign.START))
            start shouldContain "anchor=north west, align=left"
            start shouldContain "at (50.000pt, -53.000pt)"
            val end = header(base.copy(labelAlign = Geo.HeaderAlign.END))
            end shouldContain "anchor=north east, align=right"
            end shouldContain "at (230.000pt, -53.000pt)"
        }

        test("the emergency is two narrow filled rectangles before the text nodes") {
            val out = header(base.copy(labelAlign = Geo.HeaderAlign.START, labelKnockout = true))
            val marker = "\\fill[fill={rgb,255:red,250;green,250;blue,250}]"
            Regex(Regex.escape(marker)).findAll(out).count() shouldBe 2
            (out.lastIndexOf(marker) < out.indexOf("\\node")) shouldBe true
        }
    })
