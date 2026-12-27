package dev.kuml.cli

import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.io.svg.activity.smil.ActivitySmilRenderer
import dev.kuml.io.svg.stm.smil.StmSmilRenderer
import dev.kuml.io.svg.uml.smil.SequenceSmilRenderer
import dev.kuml.render.DiagramPreparation
import dev.kuml.render.PreparedDiagram
import dev.kuml.render.smil.TraceFileLoader
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.ThemeRegistry
import dev.kuml.runtime.TraceFile
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlStateMachine
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files

/**
 * `kuml render --animated` draws the base SVG with the shared emitter and only adds the SMIL overlay. The result
 * has to stay what the one-step SMIL renderers produce for the same prepared diagram.
 */
class AnimatedRenderParityTest :
    FunSpec({

        fun render(
            script: File,
            format: String = "svg",
            animated: Boolean = true,
            traceFile: File? = null,
        ): Pair<String, ExtractedDiagram.Uml> {
            val out = Files.createTempDirectory("kuml-anim-parity").resolve("out.$format").toFile()
            var extracted: ExtractedDiagram? = null
            try {
                RenderPipeline.run(
                    input = script,
                    output = out.toPath(),
                    format = format,
                    width = 1024,
                    themeName = "kuml",
                    animated = animated,
                    traceFile = traceFile,
                    extractedSink = { extracted = it },
                )
                return out.readText() to (extracted as ExtractedDiagram.Uml)
            } finally {
                out.parentFile.deleteRecursively()
            }
        }

        fun tempFile(
            suffix: String,
            content: String,
        ): File =
            Files.createTempFile("kuml-anim-parity", suffix).toFile().also {
                it.writeText(content)
                it.deleteOnExit()
            }

        fun trace(entries: List<String>): File =
            tempFile(suffix = ".json", content = """{"schema":"kuml.trace.v1","entries":[${entries.joinToString(",")}]}""")

        fun prepare(extracted: ExtractedDiagram): PreparedDiagram {
            RenderPipeline.ensureEnginesRegistered()
            return DiagramPreparation.prepare(extracted = extracted)
        }

        fun theme(): KumlTheme = requireNotNull(ThemeRegistry.get("kuml"))

        fun assertParity(
            script: File,
            traceFile: (ExtractedDiagram.Uml) -> File,
            reference: (ExtractedDiagram.Uml, PreparedDiagram, TraceFile) -> String,
        ) {
            val (_, model) = render(script = script, animated = false)
            val file = traceFile(model)
            val (actual, extracted) = render(script = script, traceFile = file)
            val expected = reference(extracted, prepare(extracted), TraceFileLoader.load(file = file))
            actual shouldContain "<animate"
            actual shouldBe expected
        }

        test("UML state diagram: CLI output equals StmSmilRenderer on the prepared diagram") {
            assertParity(
                script = File("src/test/resources/simulate/order-lifecycle.kuml.kts"),
                traceFile = { uml ->
                    val sm =
                        uml.diagram.elements
                            .filterIsInstance<UmlStateMachine>()
                            .first()
                    trace(
                        sm.vertices.mapIndexed { i, v ->
                            """{"type":"StateEntered","seqNo":$i,"timestamp":"2026-01-01T00:00:00Z","vertexId":"${v.id}"}"""
                        },
                    )
                },
                reference = { uml, prepared, loaded ->
                    StmSmilRenderer
                        .render(
                            diagram = uml.diagram,
                            stateMachine =
                                uml.diagram.elements
                                    .filterIsInstance<UmlStateMachine>()
                                    .first(),
                            layoutResult = requireNotNull(prepared.layoutResult),
                            theme = theme(),
                            options = prepared.svgOptions,
                            trace = loaded,
                        ).svg
                },
            )
        }

        test("UML activity diagram: CLI output equals ActivitySmilRenderer on the prepared diagram") {
            assertParity(
                script = File("src/test/resources/minimal-activity.kuml.kts"),
                traceFile = { uml ->
                    val nodes =
                        uml.diagram.elements
                            .filterIsInstance<UmlActivityEdge>()
                            .flatMap { listOf(it.sourceId, it.targetId) }
                    trace(
                        nodes.mapIndexed { i, id ->
                            """{"type":"TokenPlaced","seqNo":$i,"timestamp":"2026-01-01T00:00:00Z","nodeId":"$id","clock":$i}"""
                        },
                    )
                },
                reference = { uml, prepared, loaded ->
                    ActivitySmilRenderer
                        .render(
                            diagram = uml.diagram,
                            activityEdges = uml.diagram.elements.filterIsInstance<UmlActivityEdge>(),
                            layoutResult = requireNotNull(prepared.layoutResult),
                            theme = theme(),
                            options = prepared.svgOptions,
                            trace = loaded,
                        ).svg
                },
            )
        }

        test("UML sequence diagram with a fragment: CLI output equals SequenceSmilRenderer on the prepared diagram") {
            val script =
                tempFile(
                    suffix = ".kuml.kts",
                    content =
                        """
                        sequenceDiagram(name = "Submit") {
                            val frontend = lifeline(name = "Frontend")
                            val backend = lifeline(name = "Backend")
                            message(from = frontend, to = backend, label = "POST /orders")
                            alt {
                                branch(guard = "[valid]") {
                                    reply(from = backend, to = frontend, label = "201 Created")
                                }
                                branch(guard = "[invalid]") {
                                    reply(from = backend, to = frontend, label = "400 Bad Request")
                                }
                            }
                        }
                        """.trimIndent(),
                )
            assertParity(
                script = script,
                traceFile = {
                    trace(
                        listOf(
                            """{"type":"MessageSent","seqNo":0,"timestamp":"2026-01-01T00:00:00Z","messageId":"Submit::msg::1",""" +
                                """"fromLifelineId":"Submit::ll::Frontend","toLifelineId":"Submit::ll::Backend"}""",
                        ),
                    )
                },
                reference = { uml, prepared, loaded ->
                    SequenceSmilRenderer
                        .render(
                            diagram = uml.diagram,
                            layoutResult = requireNotNull(prepared.layoutResult),
                            theme = theme(),
                            options = prepared.svgOptions,
                            trace = loaded,
                        ).svg
                },
            )
        }

        test("state diagram without a state machine writes the static SVG for --animated apng") {
            val script =
                tempFile(
                    suffix = ".kuml.kts",
                    content =
                        """
                        import dev.kuml.core.model.DiagramType

                        diagram(name = "S", type = DiagramType.STATE) {
                        }
                        """.trimIndent(),
                )
            val (staticSvg, _) = render(script = script, animated = false)
            val (actual, _) = render(script = script, format = "apng")
            actual shouldBe staticSvg
        }

        test("apng without --animated writes the static SVG") {
            val script = File("src/test/resources/simulate/order-lifecycle.kuml.kts")
            val (staticSvg, _) = render(script = script, animated = false)
            val (actual, _) = render(script = script, format = "apng", animated = false)
            actual shouldBe staticSvg
            actual shouldNotContain "<animate"
        }
    })
