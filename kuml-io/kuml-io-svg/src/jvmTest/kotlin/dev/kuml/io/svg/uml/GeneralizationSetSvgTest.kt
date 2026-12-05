package dev.kuml.io.svg.uml

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.layout.LayoutFlow
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.dsl.ClassDiagramBuilder
import dev.kuml.uml.dsl.association
import dev.kuml.uml.dsl.classOf
import dev.kuml.uml.dsl.generalization
import dev.kuml.uml.dsl.generalizationSet
import dev.kuml.uml.dsl.layout
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0001 / UML-0002: generalization sets through DSL, layout bridge, ELK and the SVG renderer. */
class GeneralizationSetSvgTest :
    FunSpec(body = {
        fun render(
            diagram: KumlDiagram,
            sample: String,
        ): String {
            val setup = DiagramLayoutSetup.derive(diagram = diagram)
            val layout = setup.layout(diagram = diagram, engine = ElkLayoutEngine()).result
            val svg = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
            SampleOutput.write(filename = "generalization-sets/$sample.svg", content = svg)
            return svg
        }

        data class Box(
            val x: Float,
            val y: Float,
            val w: Float,
            val h: Float,
        )

        fun boxes(
            svg: String,
            cssClass: String,
        ): List<Box> =
            Regex("<rect[^>]*class=\"$cssClass\"[^>]*>")
                .findAll(svg)
                .map { match ->
                    fun attr(name: String) = Regex(" $name=\"([^\"]+)\"").find(match.value)!!.groupValues[1].toFloat()
                    Box(x = attr("x"), y = attr("y"), w = attr("width"), h = attr("height"))
                }.toList()

        /** Node rectangles in canvas coordinates: the translate of the node group plus the size of its first rect. */
        fun nodeBoxes(svg: String): List<Box> =
            Regex("<g id=\"[^\"]+\" transform=\"translate\\(([-\\d.]+),([-\\d.]+)\\)\">\\s*<rect([^>]*)>")
                .findAll(svg)
                .map { m ->
                    fun attr(name: String) = Regex(" $name=\"([^\"]+)\"").find(m.groupValues[3])!!.groupValues[1].toFloat()
                    Box(x = m.groupValues[1].toFloat(), y = m.groupValues[2].toFloat(), w = attr("width"), h = attr("height"))
                }.toList()

        fun assertLabelsClear(svg: String) {
            val labels = boxes(svg = svg, cssClass = "kuml-generalization-set-label")
            val nodes = nodeBoxes(svg = svg)
            check(nodes.isNotEmpty())

            fun hit(
                a: Box,
                b: Box,
            ) = a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h
            for ((i, label) in labels.withIndex()) {
                check(nodes.none { hit(a = label, b = it) }) { "label $label on a node: $nodes" }
                check(labels.drop(i + 1).none { hit(a = label, b = it) }) { "labels overlap: $labels" }
            }
        }

        fun triangles(svg: String): Int = Regex("<polygon").findAll(svg).count()

        fun ClassDiagramBuilder.devices(
            shared: Boolean?,
            name: String = "category",
            powertype: Boolean = true,
        ) {
            val device = classOf(name = "Device")
            val phone = classOf(name = "Phone")
            val tablet = classOf(name = "Tablet")
            val laptop = classOf(name = "Laptop")
            val category = if (powertype) classOf(name = "DeviceCategory") else null
            generalizationSet(
                name = name,
                isCovering = true,
                isDisjoint = true,
                powertype = category,
                sharedTarget = shared,
            ) {
                generalization(specific = phone, general = device)
                generalization(specific = tablet, general = device)
                generalization(specific = laptop, general = device)
            }
        }

        test(name = "V1 shared arrowhead: one triangle, both label lines") {
            val svg = render(diagram = classDiagram(name = "V1") { devices(shared = true) }, sample = "v1-shared")
            svg shouldContain "{complete, disjoint}"
            svg shouldContain "category : DeviceCategory"
            svg shouldNotContain "stroke-dasharray=\"6 4\""
            triangles(svg = svg) shouldBe 1
            assertLabelsClear(svg = svg)
        }

        test(name = "V2 separate arrowheads: dashed line and three triangles") {
            val svg = render(diagram = classDiagram(name = "V2") { devices(shared = false) }, sample = "v2-separate")
            svg shouldContain "stroke-dasharray=\"6 4\""
            triangles(svg = svg) shouldBe 3
            assertLabelsClear(svg = svg)
            val lineY = Regex("<polyline points=\"[-\\d.]+,([-\\d.]+)[^\"]*\" class=\"kuml-edge\" stroke-dasharray").find(svg)!!
            val tipY =
                Regex("<polygon points=\"([^\"]+)\"")
                    .findAll(svg)
                    .minOf { m -> m.groupValues[1].split(" ").minOf { it.substringAfter(",").toFloat() } }
            check(lineY.groupValues[1].toFloat() - tipY >= 16f) { "cross line too close to the triangles" }
        }

        fun ClassDiagramBuilder.twoSets() {
            val device = classOf(name = "Device")
            val phone = classOf(name = "Phone")
            val tablet = classOf(name = "Tablet")
            val battery = classOf(name = "BatteryDevice")
            val mains = classOf(name = "MainsDevice")
            generalizationSet(name = "category", sharedTarget = true) {
                generalization(specific = phone, general = device)
                generalization(specific = tablet, general = device)
            }
            generalizationSet(name = "power", isDisjoint = true, sharedTarget = false) {
                generalization(specific = battery, general = device)
                generalization(specific = mains, general = device)
            }
        }

        test(name = "V3 two sets at one general classifier: one shared head and one cross line") {
            val svg = render(diagram = classDiagram(name = "V3") { twoSets() }, sample = "v3-two-sets")
            svg shouldContain "stroke-dasharray=\"6 4\""
            triangles(svg = svg) shouldBe 3
            assertLabelsClear(svg = svg)
        }

        test(name = "V4 associations to the general classifier stay separate from the sets") {
            val diagram =
                classDiagram(name = "V4") {
                    mergeEdges = true
                    val device = classOf(name = "Device")
                    val phone = classOf(name = "Phone")
                    val tablet = classOf(name = "Tablet")
                    val owner = classOf(name = "Owner")
                    val shop = classOf(name = "Shop")
                    generalizationSet(name = "category", sharedTarget = false) {
                        generalization(specific = phone, general = device)
                        generalization(specific = tablet, general = device)
                    }
                    association(source = owner, target = device)
                    association(source = shop, target = device)
                }
            val layout = DiagramLayoutSetup.derive(diagram = diagram).layout(diagram = diagram, engine = ElkLayoutEngine()).result
            val ends =
                layout.edges.values.map { route ->
                    when (route) {
                        is dev.kuml.layout.EdgeRoute.OrthogonalRounded -> route.target
                        is dev.kuml.layout.EdgeRoute.Direct -> route.target
                        else -> error("unexpected route")
                    }
                }
            ends.distinct().size shouldBe 4
            val svg = render(diagram = diagram, sample = "v4-associations")
            triangles(svg = svg) shouldBe 2
            assertLabelsClear(svg = svg)
        }

        test(name = "V5 a set without name and power type shows only the constraints") {
            val svg =
                render(
                    diagram = classDiagram(name = "V5") { devices(shared = true, name = "", powertype = false) },
                    sample = "v5-constraints-only",
                )
            boxes(svg = svg, cssClass = "kuml-generalization-set-label").single().h shouldBe 19f
            svg shouldContain "{complete, disjoint}"
            assertLabelsClear(svg = svg)
        }

        test(name = "V6 a separate set with one member gets a 24 px tick") {
            val diagram =
                classDiagram(name = "V6") {
                    val device = classOf(name = "Device")
                    val phone = classOf(name = "Phone")
                    generalizationSet(name = "category", sharedTarget = false) { generalization(specific = phone, general = device) }
                }
            val svg = render(diagram = diagram, sample = "v6-single")
            val points = Regex("<polyline points=\"([^\"]+)\" class=\"kuml-edge\" stroke-dasharray").find(svg)!!.groupValues[1]
            val xs = points.split(" ").map { it.substringBefore(",").toFloat() }
            (xs.last() - xs.first()) shouldBe 24f
            assertLabelsClear(svg = svg)
        }

        test(name = "V7 horizontal flow") {
            val diagram =
                classDiagram(name = "V7") {
                    layout { direction = LayoutFlow.Right }
                    devices(shared = true)
                }
            val svg = render(diagram = diagram, sample = "v7-horizontal")
            triangles(svg = svg) shouldBe 1
            assertLabelsClear(svg = svg)
        }

        test(name = "V8 horizontal flow with a shared and a separate set keeps labels off the boxes") {
            val diagram =
                classDiagram(name = "V8") {
                    layout { direction = LayoutFlow.Right }
                    val device = classOf(name = "Device")
                    val phone = classOf(name = "Phone")
                    val tablet = classOf(name = "Tablet")
                    val owned = classOf(name = "Owned")
                    val leased = classOf(name = "Leased")
                    generalizationSet(name = "category", isCovering = true, isDisjoint = true, sharedTarget = true) {
                        generalization(specific = phone, general = device)
                        generalization(specific = tablet, general = device)
                    }
                    generalizationSet(name = "ownership", isDisjoint = true, sharedTarget = false) {
                        generalization(specific = owned, general = device)
                        generalization(specific = leased, general = device)
                    }
                }
            assertLabelsClear(svg = render(diagram = diagram, sample = "v8-horizontal-two-sets"))
        }

        test(name = "without sets nothing of the set rendering appears") {
            val diagram =
                classDiagram(name = "Plain") {
                    val device = classOf(name = "Device")
                    val phone = classOf(name = "Phone")
                    generalization(specific = phone, general = device)
                }
            render(diagram = diagram, sample = "plain") shouldNotContain "kuml-generalization-set"
        }

        test(name = "the grid engine keeps the set visible") {
            val diagram =
                classDiagram(name = "Grid") {
                    layoutEngine = "grid"
                    devices(shared = true)
                }
            val setup = DiagramLayoutSetup.derive(diagram = diagram)
            val layout =
                setup
                    .layout(
                        diagram = diagram,
                        engine =
                            dev.kuml.layout.grid
                                .GridLayoutEngine(),
                    ).result
            val svg = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
            SampleOutput.write(filename = "generalization-sets/grid.svg", content = svg)
            svg shouldContain "category : DeviceCategory"
        }

        test(name = "names are escaped exactly once") {
            val diagram =
                classDiagram(name = "Escape") {
                    devices(shared = true, name = "<script>&", powertype = false)
                }
            val svg = render(diagram = diagram, sample = "escape")
            svg shouldNotContain "<script>"
            svg shouldContain "&lt;script&gt;&amp;"
            svg shouldNotContain "&amp;amp;"
        }
    })
