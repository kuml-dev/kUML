package dev.kuml.io.svg.uml

import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.UmlActivity
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry as Geo

/** UML-0094: the header text of a structured node in the SVG output (position and knockout). */
class UmlStructuredHeaderSvgTest :
    FunSpec({
        val base =
            Geo.StructuredBand(
                id = "s",
                name = "Order",
                rect = Rect(origin = Point(x = 40f, y = 50f), size = Size(width = 200f, height = 120f)),
                headerHeight = Geo.STRUCT_HEAD,
            )

        fun header(
            band: Geo.StructuredBand,
            padding: Float = 24f,
        ): String {
            val b = SvgBuilder(pretty = false)
            val plan =
                Geo.Plan(
                    activity = UmlActivity(id = "A", name = "A"),
                    frame = band.rect,
                    extraLine = null,
                    structured = listOf(band),
                )
            renderUmlActivityClusterHeaders(builder = b, plan = plan, padding = padding)
            return b.toString()
        }

        test("centred text keeps the output of wave 55") {
            val out = header(base)
            out shouldContain "text-anchor=\"middle\""
            out shouldContain "x=\"${fmt2(40f + 24f + 200f / 2f)}\""
            out shouldNotContain "knockout"
            out shouldNotContain "label-line-bg"
        }

        test("START and END set the anchor and x of both lines alike") {
            for ((align, anchor) in listOf(Geo.HeaderAlign.START to "start", Geo.HeaderAlign.END to "end")) {
                val band = base.copy(labelAlign = align)
                val out = header(band)
                Regex("text-anchor=\"$anchor\"").findAll(out).count() shouldBe 2
                Regex("x=\"${fmt2(Geo.structLabelX(band) + 24f)}\"").findAll(out).count() shouldBe 2
                out shouldNotContain "middle"
            }
        }

        test("the emergency draws one narrow box per text line, before that line, with the header fill") {
            val out = header(base.copy(labelAlign = Geo.HeaderAlign.START, labelKnockout = true))
            out shouldNotContain "label-knockout"
            Regex("kuml-structured-node-label-line-bg").findAll(out).count() shouldBe 2
            val first = out.indexOf("kuml-structured-node-label-line-bg")
            val second = out.indexOf("kuml-structured-node-label-line-bg", first + 1)
            val t1 = out.indexOf("<text")
            val t2 = out.indexOf("<text", t1 + 1)
            (first in 0 until t1 && second in t1 until t2) shouldBe true
            out shouldContain "fill=\"#FAFAFA\""
        }
    })
