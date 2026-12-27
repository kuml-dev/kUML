package dev.kuml.desktop.render

import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScriptHost
import dev.kuml.render.DiagramPreparation
import dev.kuml.render.ExtractedDiagramRenderer
import dev.kuml.render.RenderOutput
import dev.kuml.render.RenderRequest
import dev.kuml.renderer.theme.core.ThemeRegistry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.File
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.time.Duration.Companion.seconds

/**
 * Wave A1f: kUML Desktop draws with the layout stage of `kuml render`. The comparison happens at runtime in the same
 * process (no checked-in goldens — layout depends on font metrics).
 */
class DesktopRenderParityTest :
    FunSpec({

        fun extract(script: String): ExtractedDiagram {
            val success = KumlScriptHost.eval(code = script) as ResultWithDiagnostics.Success
            return DiagramExtractor.extractAny(returnValue = success.value.returnValue, input = File("inline.kuml.kts"))
        }

        fun render(script: String): DesktopRenderResult.Svg =
            DesktopRenderPipeline.render(script = script, themeName = "kuml").shouldBeInstanceOf<DesktopRenderResult.Svg>()

        fun shared(script: String): String {
            DesktopEngineInit.ensure()
            val request =
                RenderRequest(
                    theme = checkNotNull(ThemeRegistry.get("kuml")),
                    blockOnErmErrors = false,
                    themeBlueprint = true,
                )
            return ExtractedDiagramRenderer
                .render(extracted = extract(script), request = request)
                .shouldBeInstanceOf<RenderOutput.Svg>()
                .svg
        }

        val samples =
            File(checkNotNull(DesktopRenderParityTest::class.java.getResource("/render-samples")).toURI())
                .listFiles()!!
                .sortedBy { it.name }

        test("there is a sample per diagram family") {
            samples.map { it.name } shouldContain "erm-martin-ecommerce.kuml.kts"
        }

        for (sample in samples) {
            test("${sample.name}: desktop SVG equals the shared renderer").config(timeout = 60.seconds) {
                render(sample.readText()).svg shouldBe shared(sample.readText())
            }
        }

        val dynamicC4 =
            """
            c4Model(name = "Checkout") {
                val customer = person(name = "Customer")
                val web = softwareSystem(name = "WebApp")
                val api = softwareSystem(name = "API Server")
                dynamicDiagram(name = "Checkout Flow") {
                    interaction(description = "Submit order", from = customer, to = web, technology = "HTTPS")
                    interaction(description = "POST /orders", from = web, to = api, technology = "HTTPS/JSON")
                    response(description = "201 Created", from = api, to = web)
                }
            }
            """.trimIndent()

        test("a C4 dynamic diagram uses the C4 layout hints").config(timeout = 60.seconds) {
            render(dynamicC4).svg shouldBe shared(dynamicC4)
        }

        val requirements =
            """
            import dev.kuml.sysml2.dsl.sysml2Model
            sysml2Model(name = "M") {
                val a = requirementDef(name = "A", reqId = "R1", text = "a")
                val b = requirementDef(name = "B", reqId = "R2", text = "b")
                reqDiagram(name = "D") {
                    include(a)
                    include(b)
                }
            }
            """.trimIndent()
        val packages =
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

        for ((name, script) in listOf("requirement" to requirements, "package" to packages)) {
            test("a SysML 2 $name diagram has the 64 px margin").config(timeout = 60.seconds) {
                DesktopEngineInit.ensure()
                val prepared = DiagramPreparation.prepare(extracted = extract(script))
                prepared.svgOptions.paddingPx shouldBe 64f
                val width =
                    Regex("viewBox=\"0 0 ([0-9.]+) ")
                        .find(render(script).svg)!!
                        .groupValues[1]
                        .toFloat()
                width shouldBe (checkNotNull(prepared.layoutResult).canvas.width + 128f plusOrMinus 0.5f)
            }
        }

        test("an element hint that ELK ignores is reported exactly once").config(timeout = 60.seconds) {
            val script =
                """
                import dev.kuml.core.dsl.layout.layout
                classDiagram(name = "Hints") {
                    val a = classOf(name = "A") { layout { col = 0; row = 0 } }
                    val b = classOf(name = "B") { layout { col = 1; row = 0 } }
                    association(source = a, target = b)
                }
                """.trimIndent()
            render(script).warnings.count { it.startsWith("[KUML-LAYOUT-W015]") } shouldBe 1
        }

        test("a layout option of a Blueprint is reported as having no effect").config(timeout = 60.seconds) {
            val script =
                """
                import dev.kuml.blueprint.dsl.blueprint
                import dev.kuml.blueprint.model.Sentiment
                blueprint(name = "Service") {
                    phase(name = "Request") { customer(name = "Fills in", sentiment = Sentiment.NEUTRAL) }
                    blueprintDiagram(name = "Blueprint") { layout { direction = Right } }
                }
                """.trimIndent()
            render(script).warnings.single() shouldContain "has no effect"
        }

        test("an ERM diagram with structural errors is still drawn").config(timeout = 60.seconds) {
            val script =
                """
                ermModel(name = "Broken") {
                    entity(name = "A") { }
                    diagram(name = "D")
                }
                """.trimIndent()
            render(script).svg shouldContain "<svg"
        }

        val aspectScripts =
            mapOf(
                "UML state" to
                    """
                    stateDiagram(name = "S") {
                        val s = initialState()
                        val a = state(name = "A")
                        val b = state(name = "B")
                        transition(source = s, target = a)
                        transition(source = a, target = b) { trigger = "go" }
                        layout { aspectRatio = 8.0 }
                    }
                    """.trimIndent(),
                "SysML 2 ACT" to
                    """
                    import dev.kuml.sysml2.dsl.sysml2Model
                    sysml2Model(name = "M") {
                        val lane = activityPartition(name = "Lane")
                        val a = actionDef(name = "A", partition = lane)
                        val b = actionDef(name = "B", partition = lane)
                        controlFlow(name = "f", source = a, target = b)
                        actDiagram(name = "D") {
                            include(a)
                            include(b)
                            layout { aspectRatio = 8.0 }
                        }
                    }
                    """.trimIndent(),
            )

        for ((name, script) in aspectScripts) {
            test("$name: the aspect ratio warning is the one of the shared preparation").config(timeout = 60.seconds) {
                DesktopEngineInit.ensure()
                val expected =
                    DiagramPreparation
                        .prepare(extracted = extract(script))
                        .layoutFindings
                        .map { "[${it.code}] ${it.message}" }
                expected.size shouldBe 1
                render(script).warnings shouldBe expected
            }
        }
    })
