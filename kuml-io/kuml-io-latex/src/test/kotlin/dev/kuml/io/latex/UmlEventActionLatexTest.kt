package dev.kuml.io.latex

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.latex.note.Pdflatex
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/** UML conformance wave 79: the shapes of send signal, accept event and accept time event actions in LaTeX. */
class UmlEventActionLatexTest :
    FunSpec(body = {
        val nodes =
            listOf(
                UmlActivityNode(id = "s", name = "Notify & go", kind = UmlActivityNodeKind.SEND_SIGNAL, signalName = "Order_1"),
                UmlActivityNode(id = "a", name = "", kind = UmlActivityNodeKind.ACCEPT_EVENT, signalName = "Cancel"),
                UmlActivityNode(id = "w", name = "", kind = UmlActivityNodeKind.ACCEPT_TIME_EVENT, timeExpression = "after 5 % min"),
            )

        fun tex(options: LatexRenderOptions = LatexRenderOptions.DEFAULT): String =
            KumlLatexRenderer.toLatex(
                diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = nodes),
                layoutResult =
                    LayoutResult(
                        engineId = LayoutEngineId("test"),
                        seed = 1L,
                        canvas = Size(width = 600f, height = 300f),
                        nodes =
                            mapOf(
                                NodeId("s") to
                                    NodeLayout(bounds = Rect(origin = Point(x = 20f, y = 30f), size = Size(width = 140f, height = 48f))),
                                NodeId("a") to
                                    NodeLayout(bounds = Rect(origin = Point(x = 200f, y = 30f), size = Size(width = 120f, height = 48f))),
                                NodeId("w") to
                                    NodeLayout(bounds = Rect(origin = Point(x = 360f, y = 30f), size = Size(width = 80f, height = 50f))),
                            ),
                        edges = emptyMap(),
                        groups = emptyMap(),
                    ),
                options = options,
            )

        test("each node keeps a named anchor node and draws its outline; texts are escaped") {
            val out = tex()
            for (id in listOf("n_s", "n_a", "n_w")) out shouldContain "($id) at"
            // Send: tip at (20 + 140, -(30 + 24)); accept: notch at (200 + 14, -54).
            out shouldContain "(160.000pt, -54.000pt)"
            out shouldContain "(214.000pt, -54.000pt)"
            // Hourglass: two triangles.
            Regex("""\\draw\[draw=black, fill=white, line width=0.6pt\]""").findAll(out).count() shouldBe 4
            out shouldContain "Notify \\& go"
            out shouldContain "Order\\_1"
            out shouldContain "after 5 \\% min"
            out shouldNotContain "kuml-classname] at (n_s"
        }

        test("the standalone document builds with pdflatex").config(enabled = Pdflatex.enabled) {
            val dir = Files.createTempDirectory("kuml-event-actions-").toFile()
            try {
                File(dir, "events.tex").writeText(tex(options = LatexRenderOptions(standalone = true)))
                val process =
                    ProcessBuilder(
                        Pdflatex.requireExecutable().path,
                        "-no-shell-escape",
                        "-interaction=nonstopmode",
                        "-halt-on-error",
                        "events.tex",
                    ).directory(dir).redirectErrorStream(true).start()
                process.outputStream.close()
                val output = process.inputStream.bufferedReader().readText()
                check(process.waitFor(120, TimeUnit.SECONDS)) { "pdflatex timed out" }
                withClue("pdflatex:\n${output.takeLast(1500)}") { process.exitValue() shouldBe 0 }
                File(dir, "events.pdf").exists() shouldBe true
            } finally {
                dir.deleteRecursively()
            }
        }
    })
