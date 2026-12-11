package dev.kuml.io.latex

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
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
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameter
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/** UML-0079: the activity frame and the parameter nodes in the LaTeX output. */
class UmlActivityParameterLatexTest :
    FunSpec(body = {
        fun box(
            x: Float,
            y: Float = 10f,
        ) = NodeLayout(bounds = Rect(origin = Point(x = x, y = y), size = Size(width = 100f, height = 40f)))

        fun layoutOf(vararg nodes: Pair<String, NodeLayout>) =
            LayoutResult(
                engineId = LayoutEngineId("test"),
                seed = 1L,
                canvas = Size(width = 600f, height = 200f),
                nodes = nodes.associate { NodeId(it.first) to it.second },
                edges =
                    mapOf(
                        EdgeId("e") to EdgeRoute.Direct(source = Point(x = 100f, y = 30f), target = Point(x = 200f, y = 30f)),
                    ),
                groups = emptyMap(),
            )

        fun param(
            name: String,
            dir: ParameterDirection,
        ) = UmlParameter(id = "act.$name", name = name, type = dev.kuml.uml.UmlTypeRef(name = "Int"), direction = dir)

        fun pnode(
            id: String,
            parameterName: String,
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = UmlActivityNodeKind.ACTIVITY_PARAMETER,
            parameterId = "act.$parameterName",
        )

        val action = UmlActivityNode(id = "a", name = "Act", kind = UmlActivityNodeKind.ACTION)

        fun diagram(
            activity: UmlActivity?,
            vararg more: dev.kuml.core.model.KumlElement,
        ) = KumlDiagram(
            name = "d",
            type = DiagramType.ACTIVITY,
            elements = listOfNotNull<dev.kuml.core.model.KumlElement>(activity) + more.toList(),
        )

        val fourParams =
            UmlActivity(
                id = "act",
                name = "Process",
                parameters =
                    listOf(
                        param("x", ParameterDirection.IN),
                        param("y", ParameterDirection.INOUT),
                        param("z", ParameterDirection.OUT),
                        param("r", ParameterDirection.RETURN),
                    ),
            )

        fun fourParamDiagram() =
            diagram(
                fourParams,
                pnode("pin", "x"),
                pnode("pio", "y"),
                pnode("pout", "z"),
                pnode("pret", "r"),
                action,
                UmlActivityEdge(id = "e", sourceId = "pin", targetId = "a", isObjectFlow = true),
            )

        fun fourParamLayout() =
            layoutOf("pin" to box(0f), "pio" to box(0f, 60f), "pout" to box(480f), "pret" to box(480f, 60f), "a" to box(200f))

        test("frame is drawn once and the parameter nodes sit on the frame edge by direction") {
            val d = fourParamDiagram()
            val l = fourParamLayout()
            val tex = KumlLatexRenderer.toLatex(diagram = d, layoutResult = l)
            "\\draw[kuml-activity-frame]".toRegex(RegexOption.LITERAL).findAll(tex).count() shouldBe 1
            tex shouldContain "kuml-activity-param"
            val fit = UmlActivityFrameGeometry.fit(layout = l, elements = d.elements, padding = 0f, frameInsetPx = 0f)!!
            val f = fit.plan.frame

            fun cx(id: String) =
                fit.layout.nodes
                    .getValue(NodeId(id))
                    .bounds
                    .let { it.origin.x + it.size.width / 2f }
            cx("pin") shouldBe (f.origin.x plusOrMinus 0.01f)
            cx("pio") shouldBe (f.origin.x plusOrMinus 0.01f)
            cx("pout") shouldBe (f.origin.x + f.size.width plusOrMinus 0.01f)
            cx("pret") shouldBe (f.origin.x + f.size.width plusOrMinus 0.01f)
        }

        test("parameters without a node appear in the second header line, no node is drawn") {
            val act = UmlActivity(id = "act", name = "Process", parameters = listOf(param("lonely", ParameterDirection.IN)))
            val tex = KumlLatexRenderer.toLatex(diagram = diagram(act, action), layoutResult = layoutOf("a" to box(200f)))
            tex shouldContain "lonely"
            tex shouldNotContain "\\node[kuml-activity-param"
        }

        test("names with LaTeX specials are escaped") {
            val act = UmlActivity(id = "act", name = "A_B & C% #1", parameters = listOf(param("p_1", ParameterDirection.IN)))
            val tex = KumlLatexRenderer.toLatex(diagram = diagram(act, action), layoutResult = layoutOf("a" to box(200f)))
            tex shouldContain "A\\_B \\& C\\% \\#1"
            tex shouldContain "p\\_1"
        }

        test("an activity without parameters gets a frame of at least the minimum width") {
            val l = layoutOf("a" to box(200f))
            val d = diagram(UmlActivity(id = "act", name = "P"), action)
            val fit = UmlActivityFrameGeometry.fit(layout = l, elements = d.elements, padding = 0f, frameInsetPx = 0f)!!
            (fit.plan.frame.size.width >= UmlActivityFrameGeometry.MIN_FRAME_WIDTH) shouldBe true
            KumlLatexRenderer.toLatex(diagram = d, layoutResult = l) shouldContain "kuml-activity-frame"
        }

        test("a diagram with an activity node but no activity renders byte-identically to the reference") {
            val d =
                diagram(
                    null,
                    action,
                    UmlActivityNode(id = "b", name = "Other", kind = UmlActivityNodeKind.ACTION),
                    UmlActivityEdge(id = "e", sourceId = "a", targetId = "b"),
                )
            val tex = KumlLatexRenderer.toLatex(diagram = d, layoutResult = layoutOf("a" to box(0f), "b" to box(200f)))
            val golden = "golden/activity/no-activity.tex"
            val dump = System.getenv("KUML_DUMP_GOLDEN")
            if (dump != null) File(dump, "no-activity.tex").writeText(tex)
            val expected =
                checkNotNull(this::class.java.classLoader.getResourceAsStream(golden)) { "missing $golden" }
                    .readBytes()
                    .toString(Charsets.UTF_8)
            tex shouldBe expected
            tex shouldNotContain "kuml-activity-frame"
        }

        test("a very long extra header line with an ellipsis is escaped") {
            val many = (1..40).map { param("longparametername$it", ParameterDirection.IN) }
            val act = UmlActivity(id = "act", name = "Process", parameters = many)
            val tex = KumlLatexRenderer.toLatex(diagram = diagram(act, action), layoutResult = layoutOf("a" to box(200f)))
            tex shouldContain "\\ldots{}"
            tex shouldNotContain "…"
        }

        test("the standalone document builds with pdflatex").config(enabled = Pdflatex.enabled) {
            val many = (1..40).map { param("longparametername$it", ParameterDirection.IN) }
            val sources =
                mapOf(
                    "four" to
                        KumlLatexRenderer.toLatex(
                            diagram = fourParamDiagram(),
                            layoutResult = fourParamLayout(),
                            options = LatexRenderOptions(standalone = true),
                        ),
                    "ellipsis" to
                        KumlLatexRenderer.toLatex(
                            diagram = diagram(UmlActivity(id = "act", name = "A_B & C", parameters = many), action),
                            layoutResult = layoutOf("a" to box(200f)),
                            options = LatexRenderOptions(standalone = true),
                        ),
                )
            val dir = Files.createTempDirectory("kuml-activity-frame-").toFile()
            try {
                for ((name, tex) in sources) {
                    File(dir, "$name.tex").writeText(tex)
                    val process =
                        ProcessBuilder(
                            Pdflatex.requireExecutable().path,
                            "-no-shell-escape",
                            "-interaction=nonstopmode",
                            "-halt-on-error",
                            "$name.tex",
                        ).directory(dir).redirectErrorStream(true).start()
                    process.outputStream.close()
                    val output = process.inputStream.bufferedReader().readText()
                    check(process.waitFor(120, TimeUnit.SECONDS)) { "pdflatex timed out" }
                    withClue("pdflatex $name:\n${output.takeLast(1500)}") { process.exitValue() shouldBe 0 }
                    File(dir, "$name.pdf").exists() shouldBe true
                }
            } finally {
                dir.deleteRecursively()
            }
        }

        test("UML-0078: an INOUT pair sits on both frame edges, the legacy single node on the left") {
            val io = UmlActivity(id = "act", name = "Process", parameters = listOf(param("y", ParameterDirection.INOUT)))
            val inN = pnode("pin", "y").copy(parameterRole = dev.kuml.uml.UmlParameterNodeRole.INPUT)
            val outN = pnode("pout", "y").copy(parameterRole = dev.kuml.uml.UmlParameterNodeRole.OUTPUT)
            val d = diagram(io, inN, outN, action)
            val l = layoutOf("pin" to box(0f), "pout" to box(0f, 60f), "a" to box(200f))
            val tex = KumlLatexRenderer.toLatex(diagram = d, layoutResult = l)
            "\\node[kuml-activity-param".toRegex(RegexOption.LITERAL).findAll(tex).count() shouldBe 2
            val fit = UmlActivityFrameGeometry.fit(layout = l, elements = d.elements, padding = 0f, frameInsetPx = 0f)!!
            val f = fit.plan.frame

            fun cx(id: String) =
                fit.layout.nodes
                    .getValue(NodeId(id))
                    .bounds
                    .let { it.origin.x + it.size.width / 2f }
            cx("pin") shouldBe (f.origin.x plusOrMinus 0.01f)
            cx("pout") shouldBe (f.origin.x + f.size.width plusOrMinus 0.01f)
        }
    })
