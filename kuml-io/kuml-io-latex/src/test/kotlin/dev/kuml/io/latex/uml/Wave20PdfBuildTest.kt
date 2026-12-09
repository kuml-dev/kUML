package dev.kuml.io.latex.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.latex.KumlLatexRenderer
import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.latex.note.Pdflatex
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlLink
import dev.kuml.uml.UmlPart
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

internal fun buildPdf(
    name: String,
    tex: String,
): String {
    val dir = Files.createTempDirectory("kuml-w20-pdf-").toFile()
    try {
        File(dir, "$name.tex").writeText(tex)
        val process =
            ProcessBuilder(Pdflatex.requireExecutable().path, "-no-shell-escape", "-interaction=nonstopmode", "-halt-on-error", "$name.tex")
                .directory(dir)
                .redirectErrorStream(true)
                .start()
        process.outputStream.close()
        val output = process.inputStream.bufferedReader().readText()
        if (!process.waitFor(60, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            error("pdflatex timed out for $name")
        }
        check(process.exitValue() == 0) { "pdflatex failed for $name:\n${output.takeLast(2000)}" }
        File(dir, "$name.pdf").exists() shouldBe true
        return output
    } finally {
        dir.deleteRecursively()
    }
}

private fun node(
    x: Float,
    y: Float,
    h: Float = 120f,
) = NodeLayout(bounds = Rect(origin = Point(x = x, y = y), size = Size(width = 160f, height = h)))

private fun layout(
    nodes: Map<NodeId, NodeLayout>,
    edges: Map<EdgeId, EdgeRoute> = emptyMap(),
) = LayoutResult(
    engineId = LayoutEngineId("test"),
    seed = 1L,
    canvas = Size(width = 600f, height = 400f),
    nodes = nodes,
    edges = edges,
    groups = emptyMap(),
)

/**
 * Builds real PDFs for the wave 20 changes (UML-0069, 0070, 0071, 0073): parts, frame, a polyline association with a
 * duplicated waypoint and an owned end, and an object diagram link. Only compile success and source are checked, no
 * byte comparison, because fonts differ between machines. Skipped when TeX is not installed (the marker in the test
 * name lets CI tell a skip from a run).
 */
class Wave20PdfBuildTest :
    StringSpec({
        val tex = Pdflatex.enabled
        val options = LatexRenderOptions(standalone = true, frame = true)

        "parts and frame of a class diagram compile (skipped when TeX is not installed)".config(enabled = tex) {
            val cls =
                UmlClass(
                    id = "G",
                    name = "G_1 & #2",
                    parts =
                        listOf(
                            UmlPart(
                                id = "G::p",
                                name = "a_b",
                                type = UmlTypeRef(name = "T"),
                                multiplicity = Multiplicity(lower = 0, upper = null),
                            ),
                        ),
                )
            val doc =
                KumlLatexRenderer.toLatex(
                    diagram = KumlDiagram(name = "x_y & 50% {z} #1 ~ ^ \\input{q}", type = DiagramType.CLASS, elements = listOf(cls)),
                    layoutResult = layout(nodes = mapOf(NodeId("G") to node(x = 40f, y = 40f, h = 140f))),
                    options = options,
                )
            doc shouldNotContain "\\input{q}"
            buildPdf(name = "w20-parts", tex = doc) shouldNotContain "Undefined control sequence"
        }

        "a polyline association with a duplicated waypoint and an owned end compiles (skipped when TeX is not installed)".config(
            enabled = tex,
        ) {
            val assoc =
                UmlAssociation(
                    id = "a",
                    ends =
                        listOf(
                            UmlAssociationEnd(typeId = "A", navigable = false),
                            UmlAssociationEnd(
                                typeId = "B",
                                role = "size",
                                multiplicity = Multiplicity(),
                                navigable = true,
                                ownedByClassifier = true,
                            ),
                        ),
                )
            val route =
                EdgeRoute.OrthogonalRounded(
                    source = Point(x = 200f, y = 100f),
                    target = Point(x = 400f, y = 100f),
                    waypoints = listOf(Point(x = 370f, y = 100f), Point(x = 370f, y = 100f)),
                    cornerRadiusPx = 8f,
                )
            val doc =
                KumlLatexRenderer.toLatex(
                    diagram =
                        KumlDiagram(
                            name = "d",
                            type = DiagramType.CLASS,
                            elements = listOf(UmlClass(id = "A", name = "A"), UmlClass(id = "B", name = "B"), assoc),
                        ),
                    layoutResult =
                        layout(
                            nodes = mapOf(NodeId("A") to node(x = 40f, y = 40f), NodeId("B") to node(x = 400f, y = 40f)),
                            edges = mapOf(EdgeId("a") to route),
                        ),
                    options = options,
                )
            buildPdf(name = "w20-polyline", tex = doc) shouldNotContain "Undefined control sequence"
        }

        "an object diagram link with roles and underlined instances compiles (skipped when TeX is not installed)".config(enabled = tex) {
            val don = UmlLinkLatexFixtures.instance(id = "don", name = "Don_1 & #")
            val josh = UmlLinkLatexFixtures.instance(id = "josh", name = "Josh")
            val link =
                UmlLink(
                    id = "l",
                    associationId = "",
                    sourceInstanceId = "don",
                    targetInstanceId = "josh",
                    sourceRoleName = "father_1",
                    targetRoleName = "son & 50%",
                )
            val doc = UmlLinkLatexFixtures.render(a = don, b = josh, link = link, options = LatexRenderOptions(standalone = true))
            buildPdf(name = "w20-link", tex = doc) shouldNotContain "Undefined control sequence"
        }

        "the frame option alone compiles around an empty-ish class diagram (skipped when TeX is not installed)".config(enabled = tex) {
            val doc =
                KumlLatexRenderer.toLatex(
                    diagram = KumlDiagram(name = "Shapes", type = DiagramType.CLASS, elements = listOf(UmlClass(id = "A", name = "A"))),
                    layoutResult = layout(nodes = mapOf(NodeId("A") to node(x = 40f, y = 40f))),
                    options = options,
                )
            buildPdf(name = "w20-frame", tex = doc) shouldNotContain "Undefined control sequence"
        }
    })
