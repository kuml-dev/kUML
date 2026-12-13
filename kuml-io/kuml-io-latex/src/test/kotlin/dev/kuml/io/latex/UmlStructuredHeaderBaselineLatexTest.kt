package dev.kuml.io.latex

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlInterruptibleRegion
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.io.File

/**
 * Wave 56b: `structured-no-hit` was regenerated on purpose (12 px more room below the header band, `STRUCT_BODY_GAP`);
 * the other cases stay byte-identical to wave 55.
 * UML-0094: TikZ output without a hit structured node header is byte-identical to wave 55. `KUML_WRITE_BASELINE=1` rewrites. */
class UmlStructuredHeaderBaselineLatexTest :
    FunSpec(body = {
        fun node(
            id: String,
            structured: Boolean = false,
            parent: String? = null,
            regions: List<String> = emptyList(),
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = UmlActivityNodeKind.ACTION,
            isStructured = structured,
            parentNodeId = parent,
            regionIds = regions,
        )

        val ids = listOf("s", "c1", "c2", "out")

        fun layout() =
            LayoutResult(
                engineId = LayoutEngineId("test"),
                seed = 1L,
                canvas = Size(width = 300f, height = 700f),
                nodes =
                    ids.withIndex().associate { (i, id) ->
                        NodeId(id) to
                            NodeLayout(bounds = Rect(origin = Point(x = 40f, y = 40f + 140f * i), size = Size(width = 160f, height = 60f)))
                    },
                edges =
                    mapOf(
                        EdgeId("c1-c2") to EdgeRoute.Direct(source = Point(x = 120f, y = 240f), target = Point(x = 120f, y = 320f)),
                    ),
                groups = emptyMap(),
            )

        fun tex(elements: List<KumlElement>): String =
            KumlLatexRenderer.toLatex(
                diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = elements),
                layoutResult = layout(),
                options = LatexRenderOptions.DEFAULT,
            )

        val region = UmlInterruptibleRegion(id = "A.region.R", name = "R")
        val cases: Map<String, List<KumlElement>> =
            mapOf(
                "region-only" to
                    listOf(
                        UmlActivity(id = "A", name = "A", regions = listOf(region)),
                        node("s"),
                        node("c1", regions = listOf("A.region.R")),
                        node("c2", regions = listOf("A.region.R")),
                        node("out"),
                    ),
                "structured-no-hit" to
                    listOf(
                        UmlActivity(id = "A", name = "A"),
                        node("s", structured = true),
                        node("c1", parent = "s"),
                        node("c2", parent = "s"),
                        node("out"),
                    ),
            )

        for ((name, elements) in cases) {
            test("baseline $name is byte-identical to wave 55") {
                val actual = tex(elements)
                val file = File("src/test/resources/structured-header-baseline/$name.tex")
                if (System.getenv("KUML_WRITE_BASELINE") == "1") file.writeText(actual)
                actual shouldBe file.readText()
            }
        }
    })
