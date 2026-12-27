package dev.kuml.cli

import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.sysml2.ControlFlowUsage
import dev.kuml.sysml2.ObjectFlowUsage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.nio.file.Files

/** `kuml render --animated` for SysML 2 state transition and activity diagrams. */
class AnimatedRenderSysml2Test :
    FunSpec({

        val actScript = File("src/test/resources/latex/sysml2-act.kuml.kts")
        val stmScript = File("src/test/resources/latex/sysml2-stm.kuml.kts")

        fun render(
            script: File,
            animated: Boolean,
            traceFile: File? = null,
        ): Pair<String, ExtractedDiagram.Sysml2> {
            val dir = Files.createTempDirectory("kuml-anim-sysml2").toFile()
            var extracted: ExtractedDiagram? = null
            try {
                val out = dir.resolve("out.svg")
                RenderPipeline.run(
                    input = script,
                    output = out.toPath(),
                    format = "svg",
                    width = 1024,
                    themeName = "kuml",
                    animated = animated,
                    traceFile = traceFile,
                    extractedSink = { extracted = it },
                )
                return out.readText() to (extracted as ExtractedDiagram.Sysml2)
            } finally {
                dir.deleteRecursively()
            }
        }

        /** Renders [actScript] with a trace that moves one token from [sourceId] to [targetId]. */
        fun renderTokenMove(
            sourceId: String,
            targetId: String,
        ): String {
            val entries =
                listOf(sourceId, targetId).mapIndexed { i, id ->
                    """{"type":"TokenPlaced","seqNo":$i,"timestamp":"2026-01-01T00:00:00Z","nodeId":"$id","clock":$i}"""
                }
            val trace = Files.createTempFile("kuml-anim-sysml2", ".json").toFile()
            try {
                trace.writeText("""{"schema":"kuml.trace.v1","entries":[${entries.joinToString(",")}]}""")
                return render(script = actScript, animated = true, traceFile = trace).first
            } finally {
                trace.delete()
            }
        }

        listOf("activity" to actScript, "state transition" to stmScript).forEach { (kind, script) ->
            test("SysML 2 $kind diagram is animated with --animated and static without it") {
                val (animated, _) = render(script = script, animated = true)
                val (static, _) = render(script = script, animated = false)
                animated shouldContain "<animate"
                static shouldContain "</svg>"
                static shouldNotContain "<animate"
            }
        }

        test("SysML 2 activity diagram moves tokens along control flows and object flows") {
            val usages =
                render(script = actScript, animated = false)
                    .second.model.usages
            val controlFlow = usages.filterIsInstance<ControlFlowUsage>().first()
            val objectFlow = usages.filterIsInstance<ObjectFlowUsage>().single()

            renderTokenMove(
                sourceId = controlFlow.sourceNodeId,
                targetId = controlFlow.targetNodeId,
            ) shouldContain "<animateMotion"
            renderTokenMove(
                sourceId = objectFlow.sourceNodeId,
                targetId = objectFlow.targetNodeId,
            ) shouldContain "<animateMotion"
        }

        test("flows to nodes not shown in the activity diagram do not take part in the animation") {
            fun script(hiddenPart: String): File =
                Files.createTempFile("kuml-anim-sysml2", ".kuml.kts").toFile().also {
                    it.deleteOnExit()
                    it.writeText(
                        """
                        import dev.kuml.sysml2.dsl.sysml2Model

                        sysml2Model(name = "Hidden") {
                            val init = initialNode()
                            val work = actionDef(name = "Work", action = "work()")
                            val done = finalNode()
                            $hiddenPart
                            controlFlow(name = "start", source = init, target = work)
                            controlFlow(name = "end", source = work, target = done)
                            actDiagram(name = "Visible part") {
                                include(node = init)
                                include(node = work)
                                include(node = done)
                            }
                        }
                        """.trimIndent(),
                    )
                }

            val withHidden =
                script(
                    hiddenPart =
                        """val hidden = actionDef(name = "Hidden", action = "hide()"); """ +
                            """controlFlow(name = "toHidden", source = work, target = hidden)""",
                )
            val withoutHidden = script(hiddenPart = "")

            render(script = withHidden, animated = true).first shouldBe render(script = withoutHidden, animated = true).first
        }
    })
