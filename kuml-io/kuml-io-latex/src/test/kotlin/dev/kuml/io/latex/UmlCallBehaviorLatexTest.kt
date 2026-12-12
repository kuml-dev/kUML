package dev.kuml.io.latex

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.io.latex.note.Pdflatex
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.uml.UmlCallBehaviorGeometry
import dev.kuml.uml.UmlActivity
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

/** UML-0083: the rectangle with the rake in the LaTeX output; activity nodes have no shapes of their own there. */
class UmlCallBehaviorLatexTest :
    FunSpec(body = {
        fun layoutOf(vararg nodes: Pair<String, Rect>) =
            LayoutResult(
                engineId = LayoutEngineId("test"),
                seed = 1L,
                canvas = Size(width = 600f, height = 300f),
                nodes = nodes.associate { NodeId(it.first) to NodeLayout(bounds = it.second) },
                edges = emptyMap(),
                groups = emptyMap(),
            )

        fun call(
            name: String,
            calls: String? = "check",
        ) = UmlActivityNode(id = "call", name = name, kind = UmlActivityNodeKind.CALL_BEHAVIOR, calledActivityId = calls)

        fun tex(
            call: UmlActivityNode,
            vararg more: KumlElement,
            options: LatexRenderOptions = LatexRenderOptions.DEFAULT,
        ): String =
            KumlLatexRenderer.toLatex(
                diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = listOf<KumlElement>(call) + more.toList()),
                layoutResult = layoutOf("call" to Rect(origin = Point(x = 20f, y = 30f), size = Size(width = 160f, height = 60f))),
                options = options,
            )

        test("four rake lines at the coordinates of the shared geometry, and the style once") {
            val out = tex(call("Check"))
            Regex("""\\draw\[kuml-call-rake\]""").findAll(out).count() shouldBe 4
            Regex("""kuml-call-rake/\.style""").findAll(out).count() shouldBe 1
            val first = UmlCallBehaviorGeometry.rakeSegments(w = 160f, h = 60f).first()
            first.first shouldBe Point(x = 144f, y = 40f)
            // Absolute: node origin (20, 30) plus the segment (164, 70); y is negated for TikZ.
            out shouldContain "\\draw[kuml-call-rake] (164.000pt, -70.000pt) -- (164.000pt, -82.000pt);"
            out shouldContain "{Check}"
        }

        test("a blank name shows the name of the called activity") {
            tex(call(""), UmlActivity(id = "check", name = "Check credit")) shouldContain "{Check credit}"
        }

        test("special characters and control characters in the name are escaped") {
            val out = tex(call("A & B_C %D\u0007"))
            out shouldContain "A \\& B\\_C \\%D"
            out shouldNotContain "\u0007"
        }

        test("a diagram without a call behavior action gets no rake style (output unchanged)") {
            val plain = UmlActivityNode(id = "call", name = "Plain", kind = UmlActivityNodeKind.ACTION)
            tex(plain) shouldNotContain "kuml-call-rake"
        }

        fun pinned(
            kind: UmlActivityNodeKind = UmlActivityNodeKind.CALL_BEHAVIOR,
            vararg pins: UmlPin,
        ) = UmlActivityNode(
            id = "call",
            name = "Check",
            kind = kind,
            calledActivityId =
                "check".takeIf {
                    kind ==
                        UmlActivityNodeKind.CALL_BEHAVIOR
                },
            pins = pins.toList(),
        )

        fun pin(
            name: String,
            dir: UmlPinDirection,
            exception: Boolean = false,
        ) = UmlPin(id = "call.$name", name = name, direction = dir, type = "T", isException = exception)

        fun texPinned(node: UmlActivityNode) =
            KumlLatexRenderer.toLatex(
                diagram =
                    KumlDiagram(
                        name = "d",
                        type = DiagramType.ACTIVITY,
                        elements = listOf<KumlElement>(node, UmlActivity(id = "check", name = "Check")),
                    ),
                layoutResult = layoutOf("call" to Rect(origin = Point(x = 20f, y = 30f), size = Size(width = 160f, height = 100f))),
                options = LatexRenderOptions.DEFAULT,
            )

        test("UML-0089: pins are drawn at the shared geometry, the pin style is written once, only with pins") {
            val out =
                texPinned(
                    pinned(
                        pins = arrayOf(pin("a", UmlPinDirection.IN), pin("r", UmlPinDirection.OUT), pin("e", UmlPinDirection.OUT, true)),
                    ),
                )
            Regex("""kuml-call-pin/\.style""").findAll(out).count() shouldBe 1
            Regex("""\\draw\[kuml-call-pin\]""").findAll(out).count() shouldBe 3
            val c = UmlCallBehaviorGeometry.pinCentres(count = 1, isInput = true, w = 160f, h = 100f).single()
            // The renderer shifts the drawing; so measure from the rake stem, which starts at local y = h - 20 = 80:
            // the pin centre sits at local y 40, that is 40 above the stem top.
            val stemTop = Regex("""kuml-call-rake\] \([-0-9.]+pt, (-?[0-9.]+)pt\)""").find(out)!!.groupValues[1].toFloat()
            val centreY = stemTop + (80f - c.second)
            val square = Regex("""kuml-call-pin\] \(([-0-9.]+)pt, (-?[0-9.]+)pt\) rectangle""").find(out)!!
            square.groupValues[2].toFloat() shouldBe centreY - 5f
            out shouldContain "\\fill"
            out shouldContain "{a : T}"
            texPinned(pinned()) shouldNotContain "kuml-call-pin"
        }

        test("UML-0089: hostile pin labels are escaped and pins on a plain action are still not drawn") {
            val out = texPinned(pinned(pins = arrayOf(UmlPin(id = "call.x", name = "A & B_C\u0007", direction = UmlPinDirection.IN))))
            out shouldContain "A \\& B\\_C"
            out shouldNotContain "\u0007"
            texPinned(pinned(UmlActivityNodeKind.ACTION, pin("a", UmlPinDirection.IN))) shouldNotContain "kuml-call-pin"
        }

        test("UML-0089: the standalone document with pins builds with pdflatex").config(enabled = Pdflatex.enabled) {
            val source =
                KumlLatexRenderer.toLatex(
                    diagram =
                        KumlDiagram(
                            name = "d",
                            type = DiagramType.ACTIVITY,
                            elements =
                                listOf<KumlElement>(
                                    pinned(pins = arrayOf(pin("a_b", UmlPinDirection.IN), pin("e", UmlPinDirection.OUT, true))),
                                ),
                        ),
                    layoutResult = layoutOf("call" to Rect(origin = Point(x = 20f, y = 30f), size = Size(width = 200f, height = 100f))),
                    options = LatexRenderOptions(standalone = true),
                )
            val dir = Files.createTempDirectory("kuml-call-pins-").toFile()
            try {
                File(dir, "call.tex").writeText(source)
                val process =
                    ProcessBuilder(
                        Pdflatex.requireExecutable().path,
                        "-no-shell-escape",
                        "-interaction=nonstopmode",
                        "-halt-on-error",
                        "call.tex",
                    ).directory(dir)
                        .redirectErrorStream(true)
                        .start()
                process.outputStream.close()
                val output = process.inputStream.bufferedReader().readText()
                check(process.waitFor(120, TimeUnit.SECONDS)) { "pdflatex timed out" }
                withClue("pdflatex:\n${output.takeLast(1500)}") { process.exitValue() shouldBe 0 }
            } finally {
                dir.deleteRecursively()
            }
        }

        test("the standalone document builds with pdflatex").config(enabled = Pdflatex.enabled) {
            val source =
                tex(call("A_B & C"), UmlActivity(id = "check", name = "Check"), options = LatexRenderOptions(standalone = true))
            val dir = Files.createTempDirectory("kuml-call-behavior-").toFile()
            try {
                File(dir, "call.tex").writeText(source)
                val process =
                    ProcessBuilder(
                        Pdflatex.requireExecutable().path,
                        "-no-shell-escape",
                        "-interaction=nonstopmode",
                        "-halt-on-error",
                        "call.tex",
                    ).directory(dir).redirectErrorStream(true).start()
                process.outputStream.close()
                val output = process.inputStream.bufferedReader().readText()
                check(process.waitFor(120, TimeUnit.SECONDS)) { "pdflatex timed out" }
                withClue("pdflatex:\n${output.takeLast(1500)}") { process.exitValue() shouldBe 0 }
                File(dir, "call.pdf").exists() shouldBe true
            } finally {
                dir.deleteRecursively()
            }
        }
    })
