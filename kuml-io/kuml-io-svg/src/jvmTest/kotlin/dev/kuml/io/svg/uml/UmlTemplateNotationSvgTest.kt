package dev.kuml.io.svg.uml

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.dsl.compositeStructureDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
import dev.kuml.layout.NodeId
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlPart
import dev.kuml.uml.dsl.PartsLayout
import dev.kuml.uml.dsl.TemplateBindingStyle
import dev.kuml.uml.dsl.attribute
import dev.kuml.uml.dsl.classOf
import dev.kuml.uml.dsl.connectByIds
import dev.kuml.uml.dsl.generalization
import dev.kuml.uml.dsl.part
import dev.kuml.uml.dsl.templateBinding
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.floats.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0025, UML-0027 and UML-0034 through DSL, layout bridge, ELK and the SVG renderer. */
class UmlTemplateNotationSvgTest :
    FunSpec(body = {
        fun layoutOf(diagram: KumlDiagram) =
            DiagramLayoutSetup.derive(diagram = diagram).layout(diagram = diagram, engine = ElkLayoutEngine()).result

        fun render(
            diagram: KumlDiagram,
            sample: String,
        ): String {
            val svg = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layoutOf(diagram), theme = PlainTheme())
            SampleOutput.write(filename = "uml-template-notation/$sample.svg", content = svg)
            return svg
        }

        fun plain(svg: String) = svg.replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

        fun store(style: TemplateBindingStyle) =
            classDiagram(name = "Stores") {
                val t = classOf(name = "Store") { templateParameter(name = "T") }
                val b = classOf(name = "ItemStore") { attribute(name = "items", type = "List") }
                templateBinding(bound = b, template = t, "T" to "Item", style = style)
            }

        test("UML-0025: the parameter box shows name : type = default and no raw angle bracket") {
            val d =
                classDiagram(name = "m") {
                    classOf(name = "Box") {
                        templateParameter(name = "T")
                        templateParameter(name = "k", parameterType = "LiteralInteger", default = "10")
                        templateParameter(name = "E", type = "Number")
                    }
                }
            val svg = render(diagram = d, sample = "parameter-type")
            svg shouldContain "k : LiteralInteger = 10"
            svg shouldContain "E &gt; Number"
            svg shouldNotContain "&amp;gt;"
        }

        test("UML-0027: the bound-name style draws one titled box and no arrow") {
            val arrow = render(diagram = store(TemplateBindingStyle.ARROW), sample = "binding-arrow")
            plain(arrow) shouldContain "«bind»"
            arrow shouldContain "ItemStore"

            val svg = render(diagram = store(TemplateBindingStyle.BOUND_NAME), sample = "binding-bound-name")
            plain(svg) shouldContain "ItemStore : Store<T -> Item>"
            plain(svg) shouldNotContain "«bind»"
            // The template is not drawn either: one class box, no template parameter box, no edge.
            Regex("class=\"kuml-class\"").findAll(svg).count() shouldBe 1
            Regex("<g id=\"edges\">\\s*</g>").containsMatchIn(svg) shouldBe true
            // The text sits inside its box.
            val layout = layoutOf(store(TemplateBindingStyle.BOUND_NAME))
            layout.nodes.keys.map { it.value } shouldBe listOf("ItemStore")
            layout.edges.size shouldBe 0
        }

        test("UML-0037: the finding example titles DieselCar, is only as high as its title and escapes special characters") {
            val d =
                classDiagram(name = "Cars") {
                    val t = classOf(name = "Car") { templateParameter(name = "E") }
                    val b = classOf(name = "DieselCar")
                    val c = classOf(name = "A&B<x>")
                    templateBinding(bound = b, template = t, "E" to "Diesel", style = TemplateBindingStyle.BOUND_NAME)
                    templateBinding(bound = c, template = t, "E" to "Gas", style = TemplateBindingStyle.BOUND_NAME)
                }
            val svg = render(diagram = d, sample = "binding-bound-name-own-name")
            plain(svg) shouldContain "DieselCar : Car<E -> Diesel>"
            svg shouldContain "A&amp;B&lt;x&gt; : Car&lt;E -&gt; Gas&gt;"
            val layout = layoutOf(d)
            layout.nodes
                .getValue(NodeId("DieselCar"))
                .bounds.size.height shouldBe 32f
        }

        test("UML-0027: a template that is used elsewhere stays visible, the binding has no arrow") {
            val d =
                classDiagram(name = "m") {
                    val t = classOf(name = "Store") { templateParameter(name = "T") }
                    val b = classOf(name = "ItemStore")
                    val sub = classOf(name = "FancyStore")
                    templateBinding(bound = b, template = t, "T" to "Item", style = TemplateBindingStyle.BOUND_NAME)
                    generalization(specific = sub, general = t)
                }
            val svg = render(diagram = d, sample = "binding-bound-name-shared-template")
            plain(svg) shouldContain "Store<T -> Item>"
            svg shouldContain "FancyStore"
            plain(svg) shouldNotContain "«bind»"
            layoutOf(d)
                .nodes.keys
                .map { it.value }
                .toSet() shouldBe setOf("Store", "ItemStore", "FancyStore")
        }

        test("UML-0034: the template is drawn above the bound class and the arrow ends at the template") {
            val d =
                classDiagram(name = "m") {
                    val t = classOf(name = "T") { templateParameter(name = "E") }
                    val b = classOf(name = "B")
                    templateBinding(bound = b, template = t, "E" to "Int")
                }
            val layout = layoutOf(d)
            val t = layout.nodes.getValue(NodeId("T")).bounds
            val b = layout.nodes.getValue(NodeId("B")).bounds
            (t.origin.y + t.size.height) shouldBeLessThan b.origin.y
            val route = layout.edges.values.single()
            // The route runs from the bound class (lower) to the template (upper): it keeps the model direction.
            (route.source.y >= b.origin.y - 1f) shouldBe true
            (route.target.y <= t.origin.y + t.size.height + 1f) shouldBe true
            (route.target.y < route.source.y) shouldBe true
            render(diagram = d, sample = "binding-above")
        }

        test("UML-0034: a template under several bindings and a generalisation: both point upward") {
            val d =
                classDiagram(name = "m") {
                    val t = classOf(name = "Store") { templateParameter(name = "T") }
                    val a = classOf(name = "A")
                    val b = classOf(name = "B")
                    val base = classOf(name = "Base")
                    val sub = classOf(name = "Sub")
                    templateBinding(bound = a, template = t, "T" to "X")
                    templateBinding(bound = b, template = t, "T" to "Y")
                    generalization(specific = sub, general = base)
                }
            val layout = layoutOf(d)

            fun top(id: String) =
                layout.nodes
                    .getValue(NodeId(id))
                    .bounds.origin.y
            top("Store") shouldBeLessThan top("A")
            top("Store") shouldBeLessThan top("B")
            top("Base") shouldBeLessThan top("Sub")
        }

        fun parts(
            row: Boolean,
            bracket: Boolean = false,
            longName: Boolean = false,
        ): KumlDiagram =
            compositeStructureDiagram(name = "Greenhouse") {
                lateinit var sensor: UmlPart
                lateinit var ctrl: UmlPart
                lateinit var pump: UmlPart
                classOf(name = "Greenhouse") {
                    if (row) partsLayout(PartsLayout.ROW)
                    sensor = part(name = "sensor", type = "Hygrometer")
                    ctrl = part(name = "ctrl", type = "Controller")
                    pump = part(type = "Pump")
                }
                connectByIds(end1Id = sensor.id, end2Id = ctrl.id, name = if (longName) "measured humidity values" else "reads")
                connectByIds(end1Id = ctrl.id, end2Id = pump.id)
                if (bracket) connectByIds(end1Id = pump.id, end2Id = sensor.id, name = "feed")
            }

        fun partBoxes(svg: String): List<Pair<Float, Float>> =
            Regex("<rect x=\"([-0-9.]+)\" y=\"([-0-9.]+)\" width=\"[-0-9.]+\" height=\"[-0-9.]+\" class=\"kuml-class kuml-part\"")
                .findAll(svg)
                .map { it.groupValues[1].toFloat() to it.groupValues[2].toFloat() }
                .toList()

        test("UML-0034: ROW puts the parts on one line, left to right, joined by horizontal lines") {
            val svg = render(diagram = parts(row = true), sample = "parts-row")
            val boxes = partBoxes(svg)
            boxes.size shouldBe 3
            boxes.map { it.second }.distinct().size shouldBe 1
            boxes.map { it.first }.zipWithNext().all { (a, b) -> a < b } shouldBe true
            val lines = Regex("<polyline points=\"([^\"]+)\" class=\"kuml-connector\"").findAll(svg).map { it.groupValues[1] }.toList()
            lines.size shouldBe 2
            lines.forEach { pts ->
                val ys = pts.split(" ").map { it.split(",")[1].toFloat() }
                ys.distinct().size shouldBe 1
            }
            Regex("class=\"kuml-connector-label\"[^>]*text-anchor=\"middle\">\\s*reads\\s*</text>").containsMatchIn(svg) shouldBe true
        }

        test("UML-0034: a long connector name widens the gap, a bracket reserves room below the row") {
            val short = partBoxes(render(diagram = parts(row = true), sample = "parts-row-short"))
            val long = partBoxes(render(diagram = parts(row = true, longName = true), sample = "parts-row-long-name"))
            val gapShort = short[1].first - short[0].first
            val gapLong = long[1].first - long[0].first
            gapLong shouldBeLessThan 1000f
            (gapLong > gapShort) shouldBe true
            val bracket = render(diagram = parts(row = true, bracket = true), sample = "parts-row-bracket")
            val polylines = Regex("<polyline points=\"([^\"]+)\"").findAll(bracket).map { it.groupValues[1] }.toList()
            // The third connector joins the first and last part: a 4-point orthogonal bracket under the row.
            polylines.count { it.split(" ").size == 4 } shouldBe 1
            val rowBottom = partBoxes(bracket)[0].second + 28f
            val bracketY =
                polylines
                    .first { it.split(" ").size == 4 }
                    .split(" ")
                    .map { it.split(",")[1].toFloat() }
                    .max()
            bracketY shouldBe (rowBottom + 8f + 0f).plusOrMinus(0.01f)
            Regex(">\\s*feed\\s*</text>").containsMatchIn(bracket) shouldBe true
        }

        test("UML-0034: the default layout is unchanged by the option machinery") {
            val svg = render(diagram = parts(row = false), sample = "parts-column")
            val boxes = partBoxes(svg)
            boxes.map { it.second }.distinct().size shouldBe 3
        }
    })
