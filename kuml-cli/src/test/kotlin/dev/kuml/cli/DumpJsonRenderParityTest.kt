package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import dev.kuml.bpmn.model.BpmnDiagram
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.ProcessDiagram
import dev.kuml.bpmn.model.renderableElements
import dev.kuml.c4.model.C4Diagram
import dev.kuml.c4.model.C4Model
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.erm.constraint.ErmConstraintChecker
import dev.kuml.erm.constraint.ViolationSeverity
import dev.kuml.erm.model.ErmDiagram
import dev.kuml.erm.model.ErmModel
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.bridge.bpmn.BpmnLayoutRefinement
import dev.kuml.render.DiagramPreparation
import dev.kuml.render.PreparedDiagram
import dev.kuml.renderer.theme.core.ThemeRegistry
import dev.kuml.sysml2.ActDiagram
import dev.kuml.sysml2.BdDiagram
import dev.kuml.sysml2.IbdDiagram
import dev.kuml.sysml2.ParDiagram
import dev.kuml.sysml2.ReqDiagram
import dev.kuml.sysml2.SeqDiagram
import dev.kuml.sysml2.StmDiagram
import dev.kuml.sysml2.Sysml2Diagram
import dev.kuml.sysml2.Sysml2Model
import dev.kuml.sysml2.Sysml2PackageDiagram
import dev.kuml.sysml2.UcDiagram
import dev.kuml.uml.UmlSerializersModule
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.nio.file.Files

/**
 * Wave A1l: `kuml dump-json` writes the layout `kuml render` computes. Its JSON is the input of the wasm playground, so
 * drawing the decoded objects must give byte for byte the SVG of `kuml render`.
 */
class DumpJsonRenderParityTest :
    FunSpec({
        val json =
            Json {
                ignoreUnknownKeys = true
                classDiscriminator = "@type"
            }
        val umlJson =
            Json {
                serializersModule = UmlSerializersModule
                ignoreUnknownKeys = true
                classDiscriminator = "@type"
            }

        fun vaultScript(prefix: String): String {
            val root = File(requireNotNull(System.getProperty("kuml.repo.root")) { "kuml.repo.root not set" })
            val dir = File(root, "kuml-tests/kuml-vault-examples-tests/src/test/resources/vault-examples")
            val file = dir.listFiles().orEmpty().single { it.name.startsWith("$prefix ") || it.name.startsWith("$prefix–") }
            return requireNotNull(Regex("(?s)```kuml\\n(.*?)\\n```").find(file.readText())) { "no kuml block: ${file.name}" }
                .groupValues[1]
        }

        class Dump(
            val diagram: String,
            val layout: String,
            val model: String?,
            val stdout: String,
            val stderr: String,
        ) {
            fun layoutResult(): LayoutResult = json.decodeFromString(LayoutResult.serializer(), layout)
        }

        /** Runs `dump-json`; the diagnostics go to the process streams, which Clikt's `test()` does not capture. */
        fun dump(script: String): Dump {
            val dir = Files.createTempDirectory("kuml-dump-json-parity").toFile()
            try {
                val input = dir.resolve("d.kuml.kts").also { it.writeText(script) }
                val diagramOut = dir.resolve("diagram.json")
                val layoutOut = dir.resolve("layout.json")
                val modelOut = dir.resolve("model.json")
                val out = ByteArrayOutputStream()
                val err = ByteArrayOutputStream()
                val originalOut = System.out
                val originalErr = System.err
                val result =
                    try {
                        System.setOut(PrintStream(out, true, "UTF-8"))
                        System.setErr(PrintStream(err, true, "UTF-8"))
                        KumlCli().test(
                            listOf(
                                "dump-json",
                                input.absolutePath,
                                "--diagram-out",
                                diagramOut.absolutePath,
                                "--layout-out",
                                layoutOut.absolutePath,
                                "--model-out",
                                modelOut.absolutePath,
                            ),
                        )
                    } finally {
                        System.setOut(originalOut)
                        System.setErr(originalErr)
                    }
                result.statusCode shouldBe 0
                return Dump(
                    diagram = diagramOut.readText(),
                    layout = layoutOut.readText(),
                    model = modelOut.takeIf { it.exists() }?.readText(),
                    stdout = out.toString("UTF-8") + result.stdout,
                    stderr = err.toString("UTF-8"),
                )
            } finally {
                dir.deleteRecursively()
            }
        }

        class Rendered(
            val svg: String,
            val extracted: ExtractedDiagram,
        )

        fun render(script: String): Rendered {
            val dir = Files.createTempDirectory("kuml-dump-json-render").toFile()
            try {
                val input = dir.resolve("d.kuml.kts").also { it.writeText(script) }
                val out = dir.resolve("d.svg")
                var extracted: ExtractedDiagram? = null
                RenderPipeline.run(
                    input = input,
                    output = out.toPath(),
                    format = "svg",
                    width = 800,
                    themeName = null,
                    extractedSink = { extracted = it },
                )
                return Rendered(svg = out.readText(), extracted = requireNotNull(extracted))
            } finally {
                dir.deleteRecursively()
            }
        }

        fun prepare(extracted: ExtractedDiagram): PreparedDiagram =
            DiagramPreparation.prepare(extracted = extracted, blockOnErmErrors = false, logDisplayWarnings = false)

        /** Draws what the JSON says, with the padding and theme of `kuml render` (neither is part of the JSON). */
        fun drawDecoded(
            dump: Dump,
            prepared: PreparedDiagram,
        ): String {
            val theme = requireNotNull(ThemeRegistry.get("kuml"))
            val options = prepared.svgOptions
            val layout = dump.layoutResult()
            val modelText = dump.model
            return when (prepared.extracted) {
                is ExtractedDiagram.Uml ->
                    KumlSvgRenderer.toSvg(
                        diagram = umlJson.decodeFromString(KumlDiagram.serializer(), dump.diagram),
                        layoutResult = layout,
                        theme = theme,
                        options = options,
                    )
                is ExtractedDiagram.C4 ->
                    KumlSvgRenderer.toSvg(
                        diagram = json.decodeFromString(C4Diagram.serializer(), dump.diagram),
                        model = json.decodeFromString(C4Model.serializer(), requireNotNull(modelText)),
                        layoutResult = layout,
                        theme = theme,
                        options = options,
                    )
                is ExtractedDiagram.Sysml2 -> {
                    val model = json.decodeFromString(Sysml2Model.serializer(), requireNotNull(modelText))
                    when (val d = json.decodeFromString(Sysml2Diagram.serializer(), dump.diagram)) {
                        is BdDiagram ->
                            KumlSvgRenderer.toSvg(
                                model = model,
                                diagram = d,
                                layoutResult = layout,
                                theme = theme,
                                options = options,
                            )
                        is IbdDiagram ->
                            KumlSvgRenderer.toSvg(
                                model = model,
                                diagram = d,
                                layoutResult = layout,
                                theme = theme,
                                options = options,
                            )
                        is UcDiagram ->
                            KumlSvgRenderer.toSvg(
                                model = model,
                                diagram = d,
                                layoutResult = layout,
                                theme = theme,
                                options = options,
                            )
                        is ReqDiagram ->
                            KumlSvgRenderer.toSvg(
                                model = model,
                                diagram = d,
                                layoutResult = layout,
                                theme = theme,
                                options = options,
                            )
                        is StmDiagram ->
                            KumlSvgRenderer.toSvg(
                                model = model,
                                diagram = d,
                                layoutResult = layout,
                                theme = theme,
                                options = options,
                            )
                        is ActDiagram ->
                            KumlSvgRenderer.toSvg(
                                model = model,
                                diagram = d,
                                layoutResult = layout,
                                theme = theme,
                                options = options,
                            )
                        is SeqDiagram ->
                            KumlSvgRenderer.toSvg(
                                model = model,
                                diagram = d,
                                layoutResult = layout,
                                theme = theme,
                                options = options,
                            )
                        is ParDiagram ->
                            KumlSvgRenderer.toSvg(
                                model = model,
                                diagram = d,
                                layoutResult = layout,
                                theme = theme,
                                options = options,
                            )
                        is Sysml2PackageDiagram ->
                            KumlSvgRenderer.toSvg(
                                model = model,
                                diagram = d,
                                layoutResult = layout,
                                theme = theme,
                                options = options,
                            )
                    }
                }
                is ExtractedDiagram.Erm -> {
                    val diagram = json.decodeFromString(ErmDiagram.serializer(), dump.diagram)
                    KumlSvgRenderer.toSvg(
                        model = json.decodeFromString(ErmModel.serializer(), requireNotNull(modelText)),
                        diagram = diagram,
                        layoutResult = layout,
                        theme = theme,
                        options = options,
                        notation = diagram.notation,
                    )
                }
                is ExtractedDiagram.Bpmn -> {
                    val model = json.decodeFromString(BpmnModel.serializer(), requireNotNull(modelText))
                    val diagram = json.decodeFromString(BpmnDiagram.serializer(), dump.diagram) as ProcessDiagram
                    KumlSvgRenderer.toSvg(
                        diagram =
                            KumlDiagram(
                                name = diagram.name,
                                type = DiagramType.BPMN_PROCESS,
                                elements = model.renderableElements(diagram),
                            ),
                        layoutResult = layout,
                        theme = theme,
                        options = options,
                    )
                }
                else -> error("no case for ${prepared.extracted}")
            }
        }

        val packageScript =
            """
            import dev.kuml.sysml2.dsl.sysml2Model
            sysml2Model(name = "M") {
                pkg("A") { partDef(name = "X", id = "A::X") }
                pkg("B") { imports("A::*"); partDef(name = "Y", id = "B::Y") }
                packageDiagram(name = "D") {
                    includeById("pkg:A")
                    includeById("pkg:B")
                }
            }
            """.trimIndent()

        fun ermNotation(notation: String): String {
            val source = vaultScript("39")
            val changed = source.replace("notation = ErmNotation.MARTIN", "notation = ErmNotation.$notation")
            changed shouldNotBe source
            return changed
        }

        val cases: List<Pair<String, () -> String>> =
            listOf(
                "C4 container (02)" to { vaultScript("02") },
                "C4 dynamic (26)" to { vaultScript("26") },
                "C4 layout block (61)" to { vaultScript("61") },
                "SysML 2 STM (04)" to { vaultScript("04") },
                "SysML 2 REQ (08)" to { vaultScript("08 SysML 2 REQ") },
                "SysML 2 BDD layout block (63)" to { vaultScript("63") },
                "SysML 2 REQ wrapColumns (52)" to { vaultScript("52") },
                "SysML 2 ACT layout block (48)" to { vaultScript("48") },
                "SysML 2 SEQ (06)" to { vaultScript("06") },
                "SysML 2 UC (47)" to { vaultScript("47") },
                "SysML 2 PAR (28)" to { vaultScript("28") },
                "SysML 2 IBD (27)" to { vaultScript("27") },
                "SysML 2 package" to { packageScript },
                "ERM Martin (39)" to { vaultScript("39") },
                "ERM layout block (62)" to { vaultScript("62") },
                "ERM Chen" to { ermNotation("CHEN") },
                "ERM IDEF1X" to { ermNotation("IDEF1X") },
                "control: UML (01)" to { vaultScript("01") },
                "control: BPMN process (30)" to { vaultScript("30") },
            )

        cases.forEach { (name, script) ->
            test("dump-json writes the layout of kuml render: $name") {
                val source = script()
                val rendered = render(source)
                val prepared = prepare(rendered.extracted)
                val computed = requireNotNull(prepared.layoutResult)
                val extracted = rendered.extracted
                val expected =
                    if (extracted is ExtractedDiagram.Bpmn && extracted.diagram is ProcessDiagram) {
                        BpmnLayoutRefinement.refineProcess(
                            elements = requireNotNull(prepared.bpmnProcessView).elements,
                            layout = computed,
                        )
                    } else {
                        computed
                    }
                val dumped = dump(source)
                val actual = dumped.layoutResult()

                actual.nodes.mapValues { it.value.bounds } shouldBe expected.nodes.mapValues { it.value.bounds }
                actual.edges shouldBe expected.edges
                actual.groups shouldBe expected.groups
                actual.canvas shouldBe expected.canvas
                actual shouldBe expected

                drawDecoded(dump = dumped, prepared = prepared) shouldBe rendered.svg
            }
        }

        // The block of vault example 62 (aspectRatio, maxWidth) changes nothing visible, so ERM gets its own script:
        // wrapping four unrelated entities is visible (two related ones look the same in every direction).
        val ermWrap =
            """
            import dev.kuml.erm.dsl.ermModel
            ermModel("S") {
                entity("A") { id() }
                entity("B") { id() }
                entity("C") { id() }
                entity("D") { id() }
                diagram(name = "D") { layout { wrapColumns = 2 } }
            }
            """.trimIndent()

        listOf(
            "C4 (61)" to { vaultScript("61") },
            "ERM wrapColumns" to { ermWrap },
            "SysML 2 BDD (63)" to { vaultScript("63") },
        ).forEach { (name, script) ->
            test("layout { } takes effect in dump-json: $name") {
                val withBlock = script()
                val withoutBlock = withBlock.replace(Regex("layout \\{[^}]*\\}"), "")
                withoutBlock shouldNotBe withBlock
                dump(withBlock).layoutResult() shouldNotBe dump(withoutBlock).layoutResult()
            }
        }

        test("layout warnings go to stderr and leave the JSON and stdout clean") {
            val dumped = dump(vaultScript("63"))
            dumped.stderr shouldContain "KUML-LAYOUT-W004"
            dumped.stdout shouldNotContain "[kuml]"
            listOf(dumped.diagram, dumped.layout, requireNotNull(dumped.model)).forEach { json.parseToJsonElement(it) }
        }

        test("an ERM model with structural errors is dumped like kuml render draws it") {
            val script =
                """
                import dev.kuml.erm.dsl.ermModel
                ermModel("S") {
                    entity("NoKey") { attribute(name = "a", type = ErmDataType.Varchar(10)) }
                    diagram(name = "D")
                }
                """.trimIndent()
            val rendered = render(script)
            val errors =
                ErmConstraintChecker()
                    .check((rendered.extracted as ExtractedDiagram.Erm).model)
                    .filter { it.severity == ViolationSeverity.ERROR }
            errors.shouldNotBeEmpty()
            dump(script).layoutResult().nodes.size shouldBe 1
        }
    })
