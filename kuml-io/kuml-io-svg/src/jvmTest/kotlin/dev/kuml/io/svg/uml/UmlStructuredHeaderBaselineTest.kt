package dev.kuml.io.svg.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlInterruptibleRegion
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.io.File

/**
 * Wave 56b: `structured-no-hit` was regenerated on purpose, a structured node now has 12 px more room between its header
 * band and its first child (`STRUCT_BODY_GAP`); `simple` and `region-only` stay byte-identical to wave 55.
 * UML-0094: diagrams without a structured node header hit by an edge are byte-identical to the output before the change
 * (wave 55). The references are text (SVG), so they do not depend on fonts. Set `KUML_WRITE_BASELINE=1` to rewrite them.
 */
class UmlStructuredHeaderBaselineTest :
    FunSpec({
        fun node(
            id: String,
            parent: String? = null,
            structured: Boolean = false,
            regions: List<String> = emptyList(),
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = UmlActivityNodeKind.ACTION,
            isStructured = structured,
            parentNodeId = parent,
            regionIds = regions,
        )

        fun edge(
            a: String,
            b: String,
        ) = UmlActivityEdge(id = "$a-$b", sourceId = a, targetId = b)

        fun svg(elements: List<KumlElement>): String {
            val d = KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = elements)
            val graph = UmlLayoutBridge.toLayoutGraph(diagram = d, sizeProvider = UmlContentSizeProvider(diagram = d))
            val layout = ElkLayoutEngine().layout(graph = graph, hints = LayoutHints.DEFAULT)
            return KumlSvgRenderer.toSvg(diagram = d, layoutResult = layout, theme = PlainTheme())
        }

        val region = UmlInterruptibleRegion(id = "A.region.R", name = "R", interruptingEdgeIds = listOf("b-c"))
        val cases: Map<String, List<KumlElement>> =
            mapOf(
                "simple" to listOf(UmlActivity(id = "A", name = "A"), node("a"), node("b"), edge("a", "b")),
                "region-only" to
                    listOf(
                        UmlActivity(id = "A", name = "A", regions = listOf(region)),
                        node("a"),
                        node("b", regions = listOf("A.region.R")),
                        node("c", regions = listOf("A.region.R")),
                        node("d"),
                        edge("a", "b"),
                        edge("b", "c"),
                        edge("b", "d"),
                    ),
                "structured-no-hit" to
                    listOf(
                        UmlActivity(id = "A", name = "A"),
                        node("s", structured = true),
                        node("c1", parent = "s"),
                        node("c2", parent = "s"),
                        edge("c1", "c2"),
                    ),
            )

        for ((name, elements) in cases) {
            test("baseline $name is byte-identical to wave 55") {
                val actual = svg(elements)
                val file = File("src/jvmTest/resources/structured-header-baseline/$name.svg")
                if (System.getenv("KUML_WRITE_BASELINE") == "1") file.writeText(actual)
                actual shouldBe file.readText()
            }
        }
    })
