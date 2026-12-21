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
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/** Wave D3: the simple actions in LaTeX: keyword, title, flag line, pins, and escaping of hostile payloads. */
class UmlSimpleActionLatexTest :
    FunSpec(body = {
        val nodes =
            listOf(
                UmlActivityNode(
                    id = "c",
                    name = "",
                    kind = UmlActivityNodeKind.CREATE_OBJECT,
                    classifierName = "\\input{/etc/passwd}\\write18{x} 50% \$a",
                    pins = listOf(UmlPin(id = "c.result", name = "result", direction = UmlPinDirection.OUT, type = "Order")),
                ),
                UmlActivityNode(
                    id = "d",
                    name = "Discard",
                    kind = UmlActivityNodeKind.DESTROY_OBJECT,
                    isDestroyLinks = true,
                    isDestroyOwnedObjects = true,
                    pins = listOf(UmlPin(id = "d.target", name = "target", direction = UmlPinDirection.IN)),
                ),
                UmlActivityNode(id = "b", name = "", kind = UmlActivityNodeKind.BROADCAST_SIGNAL, signalName = "Stop"),
            )

        fun tex(options: LatexRenderOptions = LatexRenderOptions.DEFAULT): String =
            KumlLatexRenderer.toLatex(
                diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = nodes),
                layoutResult =
                    LayoutResult(
                        engineId = LayoutEngineId("test"),
                        seed = 1L,
                        canvas = Size(width = 700f, height = 300f),
                        nodes =
                            mapOf(
                                NodeId("c") to
                                    NodeLayout(bounds = Rect(origin = Point(x = 20f, y = 30f), size = Size(width = 220f, height = 80f))),
                                NodeId("d") to
                                    NodeLayout(bounds = Rect(origin = Point(x = 260f, y = 30f), size = Size(width = 220f, height = 96f))),
                                NodeId("b") to
                                    NodeLayout(bounds = Rect(origin = Point(x = 500f, y = 30f), size = Size(width = 140f, height = 76f))),
                            ),
                        edges = emptyMap(),
                        groups = emptyMap(),
                    ),
                options = options,
            )

        test("keyword, flag line, pins and anchors are drawn; the payload is escaped") {
            val out = tex()
            for (id in listOf("n_c", "n_d", "n_b")) out shouldContain "($id) at"
            out shouldContain "\\guillemotleft{}create\\guillemotright{}"
            out shouldContain "\\guillemotleft{}broadcast\\guillemotright{}"
            out shouldContain "\\{destroyLinks, destroyOwnedObjects\\}"
            out shouldContain "result : Order"
            out shouldContain "\\textbackslash{}input\\{/etc/passwd\\}\\textbackslash{}write18\\{x\\} 50\\% \\\$a"
            out shouldNotContain "\\input{"
            out shouldNotContain "\\write18{"
        }

        test("the standalone document builds with pdflatex").config(enabled = Pdflatex.enabled) {
            val dir = Files.createTempDirectory("kuml-simple-actions-").toFile()
            try {
                File(dir, "simple.tex").writeText(tex(options = LatexRenderOptions(standalone = true)))
                val process =
                    ProcessBuilder(
                        Pdflatex.requireExecutable().path,
                        "-no-shell-escape",
                        "-interaction=nonstopmode",
                        "-halt-on-error",
                        "simple.tex",
                    ).directory(dir).redirectErrorStream(true).start()
                process.outputStream.close()
                val output = process.inputStream.bufferedReader().readText()
                check(process.waitFor(120, TimeUnit.SECONDS)) { "pdflatex timed out" }
                withClue("pdflatex:\n${output.takeLast(1500)}") { process.exitValue() shouldBe 0 }
                File(dir, "simple.pdf").exists() shouldBe true
            } finally {
                dir.deleteRecursively()
            }
        }
    })
