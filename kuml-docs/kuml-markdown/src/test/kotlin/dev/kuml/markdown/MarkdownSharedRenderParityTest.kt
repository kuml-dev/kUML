package dev.kuml.markdown

import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.render.ExtractedDiagramRenderer
import dev.kuml.render.RenderFormat
import dev.kuml.render.RenderOutput
import dev.kuml.render.RenderRequest
import dev.kuml.renderer.theme.core.ThemeRegistry
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.File
import java.nio.file.Files

/** Wave A1b: the Markdown integration draws byte for byte what the shared renderer (and so `kuml render`) draws. */
class MarkdownSharedRenderParityTest :
    FunSpec({
        fun block(script: String): String = "```kuml\n$script\n```"

        /** The asset the processor writes for one block of [script]. */
        fun processed(
            script: String,
            png: Boolean = false,
        ): ByteArray {
            val dir = Files.createTempDirectory("kuml-markdown-parity").toFile()
            try {
                val mode =
                    if (png) {
                        MarkdownOutputMode.LinkedPng(assetsDir = dir, widthPx = 800)
                    } else {
                        MarkdownOutputMode.LinkedSvg(dir)
                    }
                return MarkdownProcessor()
                    .process(input = block(script), mode = mode)
                    .assets
                    .single<File>()
                    .readBytes()
            } finally {
                dir.deleteRecursively()
            }
        }

        fun processedSvg(script: String): String = processed(script).decodeToString()

        fun shared(
            script: String,
            format: RenderFormat = RenderFormat.SVG,
        ): RenderOutput {
            val extracted = MarkdownRenderPipeline.evaluate(source = script, virtualName = "diagram-1.kuml.kts")
            ExtractedDiagramRenderer.ensureRegistries()
            return ExtractedDiagramRenderer.render(
                extracted = extracted,
                request =
                    RenderRequest(
                        theme = checkNotNull(ThemeRegistry.get("kuml")),
                        format = format,
                        widthPx = 800,
                        blockOnErmErrors = false,
                        themeBlueprint = true,
                    ),
            )
        }

        val umlRight =
            """
            classDiagram(name = "m") {
                val a = classOf(name = "Alpha")
                val b = classOf(name = "Beta")
                association(source = a, target = b)
                layout { direction = Right }
            }
            """.trimIndent()

        fun c4(layout: String) =
            """
            import dev.kuml.c4.dsl.c4Model
            c4Model(name = "Shop") {
                val user = person(name = "User")
                val shop = softwareSystem(name = "Shop")
                relationship(source = user, target = shop) { description = "uses" }
                systemContextDiagram(name = "Context") {
                    include(user, shop)
                    $layout
                }
            }
            """.trimIndent()

        val reqSatisfy =
            """
            import dev.kuml.sysml2.dsl.sysml2Model
            sysml2Model(name = "M") {
                val r = requirementDef(name = "R", reqId = "R-1", text = "The system shall work", subject = "S")
                val a = partDef(name = "A")
                val b = partDef(name = "B")
                reqDiagram(name = "D") {
                    include(definition = r)
                    include(definition = a)
                    include(definition = b)
                    satisfy(source = a, requirement = r)
                    satisfy(source = b, requirement = r)
                }
            }
            """.trimIndent()

        fun erm(layout: String) =
            """
            import dev.kuml.erm.dsl.ermModel
            ermModel("S") {
                entity("A") { id() }
                entity("B") { id() }
                entity("C") { id() }
                entity("D") { id() }
                diagram(name = "D") { $layout }
            }
            """.trimIndent()

        val brokenErm =
            """
            import dev.kuml.erm.dsl.ermModel
            ermModel("Broken") {
                entity("NoKey") { }
                diagram(name = "D")
            }
            """.trimIndent()

        val bpmn =
            """
            import dev.kuml.bpmn.dsl.*
            bpmnModel(name = "Order") {
                process(id = "p", name = "P") {
                    val start = startEvent(name = "Received")
                    val check = task(name = "Check")
                    val end = endEvent(name = "Done")
                    sequenceFlow(from = start, to = check)
                    sequenceFlow(from = check, to = end)
                }
                diagram(name = "Order", processId = "p")
            }
            """.trimIndent()

        val blueprint =
            """
            import dev.kuml.blueprint.dsl.blueprint
            import dev.kuml.blueprint.model.Sentiment
            blueprint(name = "Service") {
                phase(name = "Request") { customer(name = "Fills in", sentiment = Sentiment.NEUTRAL) }
                blueprintDiagram(name = "Blueprint") {}
            }
            """.trimIndent()

        val parityFixtures =
            listOf(
                "UML with layout direction" to umlRight,
                "C4 with layout block" to c4("layout { direction = Right }"),
                "SysML 2 REQ with its wide margin" to reqSatisfy,
                "ERM with wrapColumns" to erm("layout { wrapColumns = 2 }"),
                "BPMN process" to bpmn,
                "Blueprint" to blueprint,
            )

        parityFixtures.forEach { (name, script) ->
            test("SVG parity: $name") {
                processedSvg(script) shouldBe shared(script).shouldBeInstanceOf<RenderOutput.Svg>().svg
            }
        }

        test("PNG parity: SysML 2 REQ") {
            val expected = shared(script = reqSatisfy, format = RenderFormat.PNG).shouldBeInstanceOf<RenderOutput.Png>()
            processed(script = reqSatisfy, png = true).contentEquals(expected.bytes) shouldBe true
        }

        // Parity alone would be circular: the layout block has to change the picture.
        test("layout {} takes effect on C4") {
            processedSvg(c4("layout { direction = Right }")) shouldNotBe processedSvg(c4(""))
        }

        test("layout {} takes effect on ERM") {
            processedSvg(erm("layout { wrapColumns = 2 }")) shouldNotBe processedSvg(erm(""))
        }

        test("Blueprint keeps the theme, unlike the themeless grid of kuml render") {
            val extracted = MarkdownRenderPipeline.evaluate(source = blueprint, virtualName = "diagram-1.kuml.kts")
            val themeless =
                ExtractedDiagramRenderer.render(
                    extracted = extracted,
                    request = RenderRequest(theme = checkNotNull(ThemeRegistry.get("kuml"))),
                )
            processedSvg(blueprint) shouldNotBe themeless.shouldBeInstanceOf<RenderOutput.Svg>().svg
        }

        test("ERM with a structural error is still rendered") {
            processedSvg(brokenErm) shouldContain "<svg"
        }

        val ui =
            """
            ui(name = "Shop", lang = "en") {
                screen(title = "Home", id = "home") {
                    region(kind = RegionKind.Content) { action(label = "Buy", intent = ActionIntent.Primary) }
                }
            }
            """.trimIndent()

        test("a UI wireframe renders") {
            processedSvg(ui) shouldContain "<svg"
        }

        test("an invalid UI wireframe fails as a script error") {
            val broken =
                """
                ui(name = "Broken", lang = "en") {
                    screen(title = "Tickets") {
                        region(kind = RegionKind.Content) { collection(title = "Tickets", presentation = CollectionView.Table) { } }
                    }
                }
                """.trimIndent()
            shouldThrow<ScriptEvaluationException> { processedSvg(broken) }.message!! shouldContain "UI-VOC-001"
        }
    })
