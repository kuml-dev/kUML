package dev.kuml.ai.tools.render

import dev.kuml.ai.tools.context.AgentEditingContext
import dev.kuml.ai.tools.context.AnyKumlModel
import dev.kuml.ai.tools.result.RenderResult
import dev.kuml.ai.tools.uml.UmlEditingTools
import dev.kuml.c4.model.SystemContextDiagram
import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScriptHost
import dev.kuml.render.ExtractedDiagramRenderer
import dev.kuml.render.RenderFormat
import dev.kuml.render.RenderOutput
import dev.kuml.render.RenderRequest
import dev.kuml.renderer.theme.core.PlainTheme
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.File
import java.nio.file.Files
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.time.Duration.Companion.seconds

/** Wave A1c: `render_preview` draws what the shared renderer (and so `kuml render`) draws, in the plain theme. */
class RenderingToolsParityTest :
    FunSpec({
        fun evaluate(script: String): ExtractedDiagram {
            val result = KumlScriptHost.eval(code = script, fileName = "parity.kuml.kts")
            val success = result as ResultWithDiagnostics.Success
            val value = success.value.returnValue
            return DiagramExtractor.extractAny(returnValue = value, input = File("parity.kuml.kts"))
        }

        fun tools(ctx: AgentEditingContext): RenderingTools {
            val dir = Files.createTempDirectory("kuml-test-parity").toFile()
            dir.deleteOnExit()
            return RenderingTools(ctx = ctx, artifactStore = RenderArtifactStore.forDir(dir))
        }

        fun shared(
            extracted: ExtractedDiagram,
            format: RenderFormat = RenderFormat.SVG,
        ): RenderOutput =
            ExtractedDiagramRenderer.render(
                extracted = extracted,
                request = RenderRequest(theme = PlainTheme(), format = format, widthPx = 1024),
            )

        suspend fun toolSvg(ctx: AgentEditingContext): String =
            File(tools(ctx).renderPreview(format = "svg").shouldBeInstanceOf<RenderResult.Svg>().filePath).readText()

        fun c4Extracted(): ExtractedDiagram.C4 =
            evaluate(
                """
                import dev.kuml.c4.dsl.c4Model
                c4Model(name = "Shop") {
                    val user = person(name = "A customer of the online shop")
                    val shop = softwareSystem(name = "Shop")
                    relationship(source = user, target = shop) { description = "orders goods" }
                    systemContextDiagram(name = "Context") { include(user, shop) }
                }
                """.trimIndent(),
            ).shouldBeInstanceOf<ExtractedDiagram.C4>()

        // The synthetic diagram the tool builds: all elements, no layout block.
        fun synthetic(c4: ExtractedDiagram.C4): ExtractedDiagram.C4 =
            ExtractedDiagram.C4(
                model = c4.model,
                diagram =
                    SystemContextDiagram(
                        id = "agent-context-diagram",
                        name = c4.model.name,
                        elements = c4.model.elements.map { it.id },
                        relationships = c4.model.relationships.map { it.id },
                    ),
            )

        fun bdd(layout: String): ExtractedDiagram.Sysml2 =
            evaluate(
                """
                import dev.kuml.sysml2.dsl.sysml2Model
                sysml2Model(name = "M") {
                    val vehicle = partDef(name = "Vehicle")
                    val car = partDef(name = "Car", specializesId = "Vehicle")
                    val truck = partDef(name = "Truck", specializesId = "Vehicle")
                    bdd(name = "D") {
                        include(vehicle)
                        include(car)
                        include(truck)
                        $layout
                    }
                }
                """.trimIndent(),
            ).shouldBeInstanceOf<ExtractedDiagram.Sysml2>()

        test("UML SVG equals the shared renderer").config(timeout = 120.seconds) {
            val ctx = AgentEditingContext.emptyUml()
            val uml = UmlEditingTools(ctx)
            uml.addClass(name = "Order")
            uml.addClass(name = "Customer")
            uml.addAssociation(sourceIdOrName = "Order", targetIdOrName = "Customer")
            val model = ctx.resolveModel() as AnyKumlModel.Uml
            val diagram = model.toKumlModel().root as dev.kuml.core.model.KumlDiagram
            toolSvg(ctx) shouldBe shared(ExtractedDiagram.Uml(diagram)).shouldBeInstanceOf<RenderOutput.Svg>().svg
        }

        test("C4 SVG and PNG equal the shared renderer").config(timeout = 120.seconds) {
            val c4 = c4Extracted()
            val ctx = AgentEditingContext(initialModel = AnyKumlModel.C4(c4.model))
            val expected = synthetic(c4)
            toolSvg(ctx) shouldBe shared(expected).shouldBeInstanceOf<RenderOutput.Svg>().svg
            val result = tools(ctx).renderPreview(format = "png").shouldBeInstanceOf<RenderResult.Png>()
            val bytes = shared(expected, RenderFormat.PNG).shouldBeInstanceOf<RenderOutput.Png>().bytes
            File(result.filePath).readBytes().contentEquals(bytes) shouldBe true
            File("build/sample-output").apply { mkdirs() }.resolve("ai-c4.png").writeBytes(bytes)
        }

        test("SysML 2 SVG equals the shared renderer and the layout block of the first BDD takes effect").config(timeout = 120.seconds) {
            val withLayout = bdd("layout { direction = Right }")
            val svg = toolSvg(AgentEditingContext(initialModel = AnyKumlModel.Sysml2(withLayout.model)))
            svg shouldBe shared(withLayout).shouldBeInstanceOf<RenderOutput.Svg>().svg
            svg shouldNotBe toolSvg(AgentEditingContext(initialModel = AnyKumlModel.Sysml2(bdd("").model)))
        }

        test("latex is still refused as an unknown format").config(timeout = 120.seconds) {
            val ctx = AgentEditingContext.emptyUml()
            UmlEditingTools(ctx).addClass(name = "Order")
            tools(ctx).renderPreview(format = "latex") shouldBe RenderResult.Failure("Unknown format 'latex'. Use 'svg' or 'png'.")
        }
    })
