package dev.kuml.io.latex

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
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
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlTypeRef
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/** UML conformance wave 58: parameter directions, the partition line and guard-only edge labels in LaTeX. */
class UmlWave58LatexTest :
    FunSpec(body = {
        fun layout(
            nodes: List<String>,
            edges: List<String> = emptyList(),
        ) = LayoutResult(
            engineId = LayoutEngineId("test"),
            seed = 1L,
            canvas = Size(width = 300f, height = 500f),
            nodes =
                nodes.withIndex().associate { (i, id) ->
                    NodeId(id) to
                        NodeLayout(bounds = Rect(origin = Point(x = 40f, y = 40f + i * 140f), size = Size(width = 200f, height = 90f)))
                },
            edges =
                edges.associate {
                    EdgeId(it) to EdgeRoute.Direct(source = Point(x = 140f, y = 130f), target = Point(x = 140f, y = 180f))
                },
            groups = emptyMap(),
        )

        val hostile =
            listOf(
                "\\input{/etc/passwd}",
                "\\write18{x}",
                "\$x^2\$",
                "a & b",
                "50%",
                "#1",
                "a_b",
                "~",
                "{",
                "}",
                "]",
                "\\\\",
                "one\ntwo",
                "one\u000Ctwo",
            )

        fun activity(
            partitionNames: List<String>,
            guard: String? = null,
            weight: String? = null,
            options: LatexRenderOptions = LatexRenderOptions.DEFAULT,
        ): String {
            val lanes = (listOf("First") + partitionNames).mapIndexed { i, n -> UmlActivityPartition(id = "A.$i", name = n) }
            val ids = lanes.map { it.id }
            val elements: List<KumlElement> =
                listOf<KumlElement>(
                    UmlActivity(id = "A", name = "A", partitions = lanes),
                    UmlActivity(id = "check", name = "Check"),
                    UmlActivityNode(id = "a", name = "Ship", kind = UmlActivityNodeKind.ACTION, partitionIds = ids),
                    UmlActivityNode(id = "o", name = "Invoice", kind = UmlActivityNodeKind.OBJECT, partitionIds = ids),
                    UmlActivityNode(
                        id = "c",
                        name = "Call",
                        kind = UmlActivityNodeKind.CALL_BEHAVIOR,
                        calledActivityId = "check",
                        partitionIds = ids,
                        pins = listOf(UmlPin(id = "c.in", name = "order", direction = UmlPinDirection.IN)),
                    ),
                    UmlActivityEdge(id = "e", sourceId = "a", targetId = "o", guard = guard, weight = weight),
                )
            return KumlLatexRenderer.toLatex(
                diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = elements),
                layoutResult = layout(nodes = listOf("a", "o", "c"), edges = listOf("e")),
                options = options,
            )
        }

        /** The texts of the partition lines: the content of the stereotype nodes of the activity boxes. */
        fun partitionLines(tex: String): List<String> =
            Regex("""\\node\[kuml-stereotype] at \(\[yshift=7pt][A-Za-z0-9_]+\.center\) \{(.*)};""")
                .findAll(tex)
                .map { it.groupValues[1] }
                .toList()

        fun classTex(options: LatexRenderOptions = LatexRenderOptions.DEFAULT): String {
            val op =
                UmlOperation(
                    id = "o",
                    name = "split",
                    parameters =
                        listOf(
                            UmlParameter(id = "p", name = "a", type = UmlTypeRef(name = "Int"), direction = ParameterDirection.OUT),
                            UmlParameter(id = "q", name = "b", type = UmlTypeRef(name = "Int"), direction = ParameterDirection.INOUT),
                        ),
                )
            return KumlLatexRenderer.toLatex(
                diagram = KumlDiagram(name = "d", elements = listOf(UmlClass(id = "a", name = "C", operations = listOf(op)))),
                layoutResult = layout(nodes = listOf("a")),
                options = options,
            )
        }

        test("a signature shows out and inout") {
            classTex() shouldContain "split(out a: Int, inout b: Int)"
        }

        test("action, object and call behavior action carry the line, the pins and the rake stay") {
            val out = activity(partitionNames = listOf("Shop", "Bank"))
            partitionLines(out) shouldBe List(3) { "(Shop, Bank)" }
            out shouldContain "kuml-call-rake"
            out shouldContain "\\draw[kuml-call-pin]"
            out shouldContain "{Ship};"
            out shouldContain "{Invoice};"
        }

        test("hostile partition names are escaped and cannot break the line") {
            for (name in hostile) {
                val lines = partitionLines(activity(partitionNames = listOf(name)))
                withClue(name) {
                    lines.size shouldBe 3
                    val line = lines.first()
                    line shouldNotContain "\\input{"
                    line shouldNotContain "\\write18"
                    line shouldNotContain "\n"
                    line shouldNotContain "\u000C"
                    // No special character without its backslash once the escape macros are taken away.
                    val rest =
                        line
                            .replace("\\textbackslash{}", "")
                            .replace("\\textasciitilde{}", "")
                            .replace("\\textasciicircum{}", "")
                            .replace(Regex("""\\[{}$&#%_]"""), "")
                    Regex("""[\\{}$&#%_~^]""").containsMatchIn(rest) shouldBe false
                }
            }
        }

        test("guard only, weight only, both and none") {
            val none = activity(partitionNames = emptyList())
            activity(partitionNames = emptyList(), guard = "ok") shouldContain "[ok]"
            activity(partitionNames = emptyList(), guard = "") shouldContain "[]"
            activity(partitionNames = emptyList(), weight = "2") shouldContain "\\{weight = 2\\}"
            activity(partitionNames = emptyList(), guard = "ok", weight = "2") shouldContain "[ok] \\{weight = 2\\}"
            none shouldNotContain "[ok]"
            none shouldNotContain "weight"
        }

        test("a hostile guard is escaped once and stays on one line") {
            val out = activity(partitionNames = emptyList(), guard = "\\input{x} & 50%\n\u000Cy_z")
            out shouldContain "[\\textbackslash{}input\\{x\\} \\& 50\\%  y\\_z]"
            out shouldNotContain "\\input{x}"
        }

        fun build(
            source: String,
            prefix: String,
        ) {
            val dir = Files.createTempDirectory(prefix).toFile()
            try {
                File(dir, "w58.tex").writeText(source)
                val process =
                    ProcessBuilder(
                        Pdflatex.requireExecutable().path,
                        "-no-shell-escape",
                        "-interaction=nonstopmode",
                        "-halt-on-error",
                        "w58.tex",
                    ).directory(dir).redirectErrorStream(true).start()
                process.outputStream.close()
                val output = process.inputStream.bufferedReader().readText()
                check(process.waitFor(120, TimeUnit.SECONDS)) { "pdflatex timed out" }
                withClue("pdflatex:\n${output.takeLast(1500)}") { process.exitValue() shouldBe 0 }
                File(dir, "w58.pdf").exists() shouldBe true
            } finally {
                dir.deleteRecursively()
            }
        }

        test("hostile names and guards build with pdflatex").config(enabled = Pdflatex.enabled) {
            val standalone = LatexRenderOptions(standalone = true)
            for ((i, names) in hostile.chunked(3).withIndex()) {
                build(
                    source = activity(partitionNames = names, guard = names.joinToString(" "), options = standalone),
                    prefix = "kuml-w58-$i-",
                )
            }
            // The cut name (…), the count of the rest and guillemets.
            build(
                source =
                    activity(
                        partitionNames = listOf("«" + "long ".repeat(20), "B", "C", "D"),
                        guard = "«g» …",
                        options = standalone,
                    ),
                prefix = "kuml-w58-cut-",
            )
            build(source = classTex(options = standalone), prefix = "kuml-w58-class-")
        }
    })
