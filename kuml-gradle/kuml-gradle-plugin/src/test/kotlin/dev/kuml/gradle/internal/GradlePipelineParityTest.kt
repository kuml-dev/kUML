package dev.kuml.gradle.internal

import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.render.ExtractedDiagramRenderer
import dev.kuml.render.RenderFormat
import dev.kuml.render.RenderOutput
import dev.kuml.render.RenderRequest
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.File
import java.nio.file.Files
import kotlin.time.Duration.Companion.seconds

/** Wave A1c: the Gradle pipeline draws byte for byte what the shared renderer (and so `kuml render`) draws. */
class GradlePipelineParityTest :
    FunSpec({
        val theme = GradlePipeline.resolveTheme("kuml")

        fun evaluate(script: String): ExtractedDiagram {
            val file =
                Files.createTempFile("parity", ".kuml.kts").toFile().apply {
                    deleteOnExit()
                    writeText(script)
                }
            return GradlePipeline.evaluate(file)
        }

        fun shared(
            extracted: ExtractedDiagram,
            format: RenderFormat = RenderFormat.SVG,
        ): RenderOutput =
            ExtractedDiagramRenderer.render(
                extracted = extracted,
                request = RenderRequest(theme = theme, format = format, widthPx = 800, blockOnErmErrors = false),
            )

        fun sharedSvg(extracted: ExtractedDiagram): String = shared(extracted).shouldBeInstanceOf<RenderOutput.Svg>().svg

        fun sharedPng(extracted: ExtractedDiagram): ByteArray =
            shared(extracted, RenderFormat.PNG).shouldBeInstanceOf<RenderOutput.Png>().bytes

        fun gradleSvg(
            extracted: ExtractedDiagram,
            warnings: MutableList<String> = mutableListOf(),
        ): String = GradlePipeline.renderSvg(extracted = extracted, theme = theme, warn = { warnings += it })

        fun gradlePng(extracted: ExtractedDiagram): ByteArray =
            GradlePipeline.renderPng(extracted = extracted, theme = theme, widthPx = 800)

        fun sample(
            name: String,
            bytes: ByteArray,
        ) {
            val dir = File("build/sample-output").apply { mkdirs() }
            dir.resolve("$name.png").writeBytes(bytes)
        }

        fun erm(layout: String) =
            """
            import dev.kuml.erm.dsl.ermModel
            ermModel("S") {
                entity("Customer") { id() }
                entity("Order") { id() }
                entity("Item") { id() }
                entity("Product") { id() }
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

        fun bdd(layout: String) =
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

        test("ERM renders to SVG and PNG like the shared renderer").config(timeout = 120.seconds) {
            val extracted = evaluate(erm("layout { wrapColumns = 2 }"))
            gradleSvg(extracted) shouldBe sharedSvg(extracted)
            val png = gradlePng(extracted)
            png.contentEquals(sharedPng(extracted)) shouldBe true
            sample("erm", png)
        }

        test("ERM with a structural error is still rendered and the violation is warned").config(timeout = 120.seconds) {
            val warnings = mutableListOf<String>()
            gradleSvg(evaluate(brokenErm), warnings) shouldContain "<svg"
            warnings.any { it.startsWith("[ERM ERROR]") } shouldBe true
        }

        listOf(
            "sysml2-bdd" to ::bdd,
            "c4" to ::c4,
        ).forEach { (name, script) ->
            test("$name with a layout block renders like the shared renderer and the block takes effect").config(timeout = 120.seconds) {
                val extracted = evaluate(script("layout { direction = Right }"))
                val svg = gradleSvg(extracted)
                svg shouldBe sharedSvg(extracted)
                val png = gradlePng(extracted)
                png.contentEquals(sharedPng(extracted)) shouldBe true
                // Parity alone would be circular: the block has to change the picture.
                svg shouldNotBe gradleSvg(evaluate(script("")))
                sample(name, png)
                sample("$name-without-layout", gradlePng(evaluate(script(""))))
            }
        }

        test("C4 ids do not depend on scripts evaluated earlier in the same daemon").config(timeout = 120.seconds) {
            val first = gradleSvg(evaluate(c4("")))
            evaluate(c4(""))
            val later = gradleSvg(evaluate(c4("")))
            later shouldBe first
            later shouldContain "c4-0"
        }

        test("a layout finding reaches warn").config(timeout = 120.seconds) {
            val warnings = mutableListOf<String>()
            gradleSvg(evaluate(c4("layout { sameLayer(\"Nope\", \"User\") }")), warnings)
            warnings.any { it.startsWith("[kuml] WARNING [KUML-LAYOUT-W004]") } shouldBe true
        }
    })
