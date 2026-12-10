package dev.kuml.io.svg

import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.ParameterEffectKind
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/**
 * V3.0.11 — regression guard for the UML-Activity-Diagramm CSS gap.
 *
 * `UmlV11Svg.renderUmlActivityNode` emits SVG elements with the classes
 * `kuml-action`, `kuml-decision`, `kuml-fork-bar`, `kuml-pseudostate` and
 * `kuml-final-outer`. Before V3.0.11 the `SvgDocument.buildDefs` CSS block
 * forgot to define any of them — the result was solid-black-filled shapes
 * (SVG default for unstyled `<rect>` / `<polygon>`) that swallowed both the
 * action text and the arrow tips of incoming edges.
 *
 * This test rebuilds a minimal activity diagram with one node of each kind
 * and asserts that **every CSS class referenced by the activity renderer is
 * actually defined in the `<style>` block of the produced SVG**. If a new
 * activity-node kind ever appears, add it here so the CSS gap cannot
 * silently regress.
 */
class UmlActivityNodeSvgTest :
    FunSpec({

        test("activity-diagram CSS classes are all defined in <style>") {
            // One node of each kind — ensures the renderer emits every CSS
            // class we expect to find styled.
            val kinds = UmlActivityNodeKind.values()
            val nodes =
                kinds.mapIndexed { i, kind ->
                    UmlActivityNode(id = "n$i", name = "node-$i", kind = kind)
                }
            val diagram = KumlDiagram(name = "ActivityCssSmokeTest", elements = nodes)
            val layoutResult =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = null,
                    canvas = Size(width = 1000f, height = 200f),
                    nodes =
                        nodes
                            .mapIndexed { i, n ->
                                NodeId(n.id) to
                                    NodeLayout(
                                        bounds = Rect(origin = Point(x = 20f + i * 130f, y = 40f), size = Size(width = 120f, height = 80f)),
                                    )
                            }.toMap(),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )

            val svg = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layoutResult, theme = PlainTheme())

            // Every class the renderer references must have a CSS rule in
            // the <style> block, otherwise the shape falls back to black-
            // filled and the diagram is unreadable.
            svg shouldContain ".kuml-action {"
            svg shouldContain ".kuml-decision {"
            svg shouldContain ".kuml-fork-bar {"
            svg shouldContain ".kuml-pseudostate {"
            svg shouldContain ".kuml-final-outer {"

            // Sanity: the action box must use the background colour as fill —
            // not the SVG default (black). PlainTheme background is #FFFFFF.
            svg shouldContain ".kuml-action { fill: #FFFFFF;"
            svg shouldContain ".kuml-decision { fill: #FFFFFF;"
            svg shouldContain ".kuml-final-outer { fill: #FFFFFF;"
            // Initial-Marker / Fork-Join-Bar are filled with the foreground
            // colour (canonical UML notation: a solid dot / solid bar).
            svg shouldContain ".kuml-pseudostate { fill: #000000;"
            svg shouldContain ".kuml-fork-bar { fill: #000000;"
        }

        fun svgOf(node: UmlActivityNode): String {
            val diagram = KumlDiagram(name = "Pins", elements = listOf(node))
            val layoutResult =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = null,
                    canvas = Size(width = 400f, height = 200f),
                    nodes =
                        mapOf(
                            NodeId(node.id) to
                                NodeLayout(bounds = Rect(origin = Point(x = 50f, y = 40f), size = Size(width = 300f, height = 100f))),
                        ),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )
            return KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layoutResult, theme = PlainTheme())
        }

        val withPins =
            UmlActivityNode(
                id = "a",
                name = "Pay",
                kind = UmlActivityNodeKind.ACTION,
                pins =
                    listOf(
                        UmlPin(
                            id = "a.order",
                            name = "order",
                            direction = UmlPinDirection.IN,
                            type = "Order",
                            multiplicity = "0..*",
                            effect = ParameterEffectKind.READ,
                        ),
                        UmlPin(id = "a.n&<m>", name = "n&<m>", direction = UmlPinDirection.IN, isStream = true),
                        UmlPin(id = "a.ok", name = "ok", direction = UmlPinDirection.OUT),
                        UmlPin(id = "a.fail", name = "fail", direction = UmlPinDirection.OUT, isException = true),
                    ),
            )

        test("pins are plain squares on the left and right edge, the exception pin has a triangle") {
            val svg = svgOf(withPins)
            Regex("""<rect[^>]*class="kuml-action kuml-uml-pin"[^>]*>""").findAll(svg).count() shouldBe 4
            svg shouldContain "data-pin-direction=\"in\""
            svg shouldContain "data-pin-direction=\"out\""
            // input squares are centred on x = 0, output squares on x = 300 (box width), side 10
            svg shouldContain "<rect id=\"a.order\" x=\"-5\""
            svg shouldContain "<rect id=\"a.ok\" x=\"295\""
            Regex("""<rect[^>]*kuml-uml-pin"[^>]*\brx=""").containsMatchIn(svg) shouldBe false
            Regex("""<polygon[^>]*kuml-uml-pin-exception""").findAll(svg).count() shouldBe 1
        }

        test("pin labels combine type, multiplicity, effect and stream; special characters are escaped once") {
            val svg = svgOf(withPins).replace(Regex(">\\s+"), ">").replace(Regex("\\s+<"), "<")
            svg shouldContain ">order : Order [0..*] {read}<"
            svg shouldContain ">n&amp;&lt;m&gt; {stream}<"
            svg shouldContain "id=\"a.n&amp;&lt;m&gt;\""
            svg shouldNotContain "&amp;amp;"
            svg shouldNotContain "&amp;lt;"
        }

        test("an action without pins draws no pin element") {
            val svg = svgOf(withPins.copy(pins = emptyList()))
            svg shouldNotContain "kuml-uml-pin"
            svg shouldNotContain "data-pin-direction"
        }

        test("an object node never draws pins") {
            svgOf(withPins.copy(kind = UmlActivityNodeKind.OBJECT)) shouldNotContain "kuml-uml-pin"
        }
    })
