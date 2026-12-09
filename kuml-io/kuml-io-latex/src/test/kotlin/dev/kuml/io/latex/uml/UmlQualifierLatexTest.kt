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
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/** UML-0051: the LaTeX renderer draws a qualifier box and starts the line behind it; with TeX installed it is built for real. */
class UmlQualifierLatexTest :
    StringSpec({
        val diagram =
            KumlDiagram(
                name = "Q",
                type = DiagramType.CLASS,
                elements =
                    listOf(
                        UmlClass(id = "A", name = "Bank"),
                        UmlClass(id = "B", name = "Person"),
                        UmlAssociation(
                            id = "e",
                            ends =
                                listOf(
                                    UmlAssociationEnd(typeId = "A"),
                                    UmlAssociationEnd(
                                        typeId = "B",
                                        qualifiers = listOf(UmlProperty(id = "q", name = "account_no", type = UmlTypeRef(name = "Int"))),
                                    ),
                                ),
                        ),
                    ),
            )
        val layout =
            LayoutResult(
                engineId = LayoutEngineId("test"),
                seed = 1L,
                canvas = Size(width = 600f, height = 300f),
                nodes =
                    mapOf(
                        NodeId("A") to
                            NodeLayout(bounds = Rect(origin = Point(x = 40f, y = 40f), size = Size(width = 160f, height = 100f))),
                        NodeId("B") to
                            NodeLayout(bounds = Rect(origin = Point(x = 400f, y = 40f), size = Size(width = 160f, height = 100f))),
                    ),
                edges = mapOf(EdgeId("e") to EdgeRoute.Direct(source = Point(x = 200f, y = 90f), target = Point(x = 400f, y = 90f))),
                groups = emptyMap(),
            )

        "the box is drawn and the line starts behind it" {
            val tex = KumlLatexRenderer.toLatex(diagram = diagram, layoutResult = layout, options = LatexRenderOptions(standalone = true))
            tex shouldContain "account\\_no : Int"
            // "account_no : Int" = 16 chars * 6 + 8 = 104 wide; the line starts at 200 + 104 + padding-free offsets
            tex shouldNotContain "(200pt, -90pt) --"
        }

        "the qualifier diagram compiles (skipped when TeX is not installed)".config(enabled = Pdflatex.enabled) {
            val tex = KumlLatexRenderer.toLatex(diagram = diagram, layoutResult = layout, options = LatexRenderOptions(standalone = true))
            val dir = Files.createTempDirectory("kuml-qualifier-pdf-").toFile()
            try {
                File(dir, "q.tex").writeText(tex)
                val process =
                    ProcessBuilder(
                        Pdflatex.requireExecutable().path,
                        "-no-shell-escape",
                        "-interaction=nonstopmode",
                        "-halt-on-error",
                        "q.tex",
                    ).directory(dir)
                        .redirectErrorStream(true)
                        .start()
                process.outputStream.close()
                val output = process.inputStream.bufferedReader().readText()
                if (!process.waitFor(60, TimeUnit.SECONDS)) {
                    process.destroyForcibly()
                    error("pdflatex timed out")
                }
                check(process.exitValue() == 0) { "pdflatex failed:\n${output.takeLast(2000)}" }
                File(dir, "q.pdf").exists() shouldBe true
            } finally {
                dir.deleteRecursively()
            }
        }
    })
