package dev.kuml.io.svg.uml

import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.NodeId
import dev.kuml.layout.Rect
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.grid.GridLayoutEngine
import dev.kuml.layout.polylinePoints
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.dsl.association
import dev.kuml.uml.dsl.classOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** UML-0085: grid edges must not run through foreign boxes (real pipeline: DSL, bridge, grid engine, SVG). */
class GridEdgeAvoidanceSvgTest :
    FunSpec(body = {
        test(name = "window with three siblings in one row: no edge crosses a foreign box") {
            val diagram =
                dev.kuml.core.dsl.classDiagram(name = "Grid Avoidance") {
                    layoutEngine = "grid"
                    val window = classOf(name = "Window")
                    val area = classOf(name = "Area")
                    val border = classOf(name = "Border")
                    val canvas = classOf(name = "Canvas")
                    association(source = window, target = area)
                    association(source = window, target = border)
                    association(source = window, target = canvas)
                }
            val setup = DiagramLayoutSetup.derive(diagram = diagram)
            val layout = setup.layout(diagram = diagram, engine = GridLayoutEngine()).result
            val svg = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
            SampleOutput.write(filename = "grid-avoidance/uml-0085.svg", content = svg)
            svg shouldContain "Canvas"

            val boxes: Map<NodeId, Rect> = layout.nodes.mapValues { it.value.bounds }
            val minTop = boxes.values.minOf { it.origin.y }
            var rerouted = 0
            for ((_, route) in layout.edges) {
                val pts = route.polylinePoints()
                if (route is EdgeRoute.OrthogonalRounded && route.waypoints.any { it.y < minTop }) rerouted++
                for ((_, box) in boxes) {
                    val x0 = box.origin.x + 1f
                    val x1 = box.origin.x + box.size.width - 1f
                    val y0 = box.origin.y + 1f
                    val y1 = box.origin.y + box.size.height - 1f
                    for (i in 0 until pts.size - 1) {
                        val a = pts[i]
                        val b = pts[i + 1]
                        // Segments are axis-parallel: the bounding box test is exact.
                        val hit = maxOf(a.x, b.x) > x0 && minOf(a.x, b.x) < x1 && maxOf(a.y, b.y) > y0 && minOf(a.y, b.y) < y1
                        hit shouldBe false
                    }
                }
            }
            (rerouted >= 2) shouldBe true
        }
    })
