package dev.kuml.cli

import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.render.ExtractedDiagramRenderer
import dev.kuml.render.RenderFormat
import dev.kuml.render.RenderOutput
import dev.kuml.render.RenderRequest
import dev.kuml.renderer.theme.core.ThemeRegistry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.File
import java.nio.file.Files

/**
 * Wave A1a: the shared in-memory renderer (web and MCP) draws byte for byte what `kuml render` draws. Both sides
 * use the same extracted object, so only the render path differs. All comparisons happen in the same run.
 */
class SharedRenderParityTest :
    FunSpec({
        fun vaultScript(prefix: String): String {
            val root = File(requireNotNull(System.getProperty("kuml.repo.root")) { "kuml.repo.root not set" })
            val dir = File(root, "kuml-tests/kuml-vault-examples-tests/src/test/resources/vault-examples")
            val file = dir.listFiles().orEmpty().single { it.name.startsWith("$prefix ") || it.name.startsWith("$prefix–") }
            return requireNotNull(Regex("(?s)```kuml\\n(.*?)\\n```").find(file.readText())) { "no kuml block: ${file.name}" }
                .groupValues[1]
        }

        class Cli(
            val bytes: ByteArray,
            val extracted: ExtractedDiagram,
            val outcome: RenderOutcome,
        )

        fun cli(
            script: String,
            format: String = "svg",
            notation: String? = null,
        ): Cli {
            val dir = Files.createTempDirectory("kuml-shared-parity")
            try {
                val input = dir.resolve("d.kuml.kts").toFile().also { it.writeText(script) }
                val out = dir.resolve("d.$format")
                var extracted: ExtractedDiagram? = null
                val outcome =
                    RenderPipeline.run(
                        input = input,
                        output = out,
                        format = format,
                        width = 800,
                        themeName = null,
                        notation = notation,
                        extractedSink = { extracted = it },
                    )
                return Cli(bytes = Files.readAllBytes(out), extracted = requireNotNull(extracted), outcome = outcome)
            } finally {
                dir.toFile().deleteRecursively()
            }
        }

        fun shared(
            extracted: ExtractedDiagram,
            format: RenderFormat = RenderFormat.SVG,
            notation: String? = null,
            watermark: Boolean = false,
        ): RenderOutput {
            ExtractedDiagramRenderer.ensureRegistries()
            return ExtractedDiagramRenderer.render(
                extracted = extracted,
                request =
                    RenderRequest(
                        theme = ThemeRegistry.get("kuml")!!,
                        format = format,
                        widthPx = 800,
                        notation = notation,
                        watermark = watermark,
                    ),
            )
        }

        fun assertSvgParity(
            script: String,
            notation: String? = null,
        ) {
            val expected = cli(script = script, notation = notation)
            val actual = shared(extracted = expected.extracted, notation = notation).shouldBeInstanceOf<RenderOutput.Svg>()
            actual.svg shouldBe expected.bytes.decodeToString()
        }

        val vault =
            listOf(
                "02",
                "09",
                "23",
                "24",
                "25",
                "26",
                "03",
                "04",
                "05",
                "06",
                "07 SysML 2 ACT",
                "08 SysML 2 REQ",
                "27",
                "28",
                "39",
                "30",
                "32",
                "36",
                "37",
                "01",
                "18",
                "33",
                "53",
                "54",
                "55",
            )
        vault.forEach { prefix ->
            test("SVG parity: vault example $prefix") { assertSvgParity(vaultScript(prefix)) }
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

        val c4Right =
            """
            import dev.kuml.c4.dsl.c4Model
            c4Model(name = "Shop") {
                val user = person(name = "User")
                val shop = softwareSystem(name = "Shop")
                relationship(source = user, target = shop) { description = "uses" }
                systemContextDiagram(name = "Context") {
                    include(user, shop)
                    layout { direction = Right }
                }
            }
            """.trimIndent()

        val bddRight =
            """
            import dev.kuml.sysml2.dsl.sysml2Model
            sysml2Model(name = "M") {
                val a = partDef(name = "A")
                val b = partDef(name = "B", specializesId = a.id)
                bdd(name = "D") {
                    include(definition = a)
                    include(definition = b)
                    layout { direction = Right }
                }
            }
            """.trimIndent()

        val ermRight =
            """
            import dev.kuml.erm.dsl.ermModel
            ermModel("S") {
                val a = entity("A") { id() }
                entity("B") {
                    id()
                    foreignKey(name = "a_id", references = a, nullable = false)
                }
                diagram(name = "D") { layout { direction = Right } }
            }
            """.trimIndent()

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

        test("SVG parity: SysML 2 package diagram") { assertSvgParity(packageScript) }
        test("SVG parity: REQ with satisfy edges") { assertSvgParity(reqSatisfy) }
        test("SVG parity: layout direction on C4") { assertSvgParity(c4Right) }
        test("SVG parity: layout direction on BDD") { assertSvgParity(bddRight) }
        test("SVG parity: layout direction on ERM") { assertSvgParity(ermRight) }
        // Two related entities look the same in every direction; wrapping four unrelated ones does not.
        test("SVG parity: layout wrapColumns on ERM") { assertSvgParity(ermWrap) }
        test("SVG parity: ERM Chen") { assertSvgParity(script = vaultScript("39"), notation = "chen") }
        test("SVG parity: ERM IDEF1X") { assertSvgParity(script = vaultScript("39"), notation = "idef1x") }

        fun assertPngParity(script: String) {
            val expected = cli(script = script, format = "png")
            val actual = shared(extracted = expected.extracted, format = RenderFormat.PNG).shouldBeInstanceOf<RenderOutput.Png>()
            actual.bytes.contentEquals(expected.bytes) shouldBe true
        }

        listOf("08 SysML 2 REQ", "04", "07 SysML 2 ACT", "39", "26").forEach { prefix ->
            test("PNG parity: vault example $prefix") { assertPngParity(vaultScript(prefix)) }
        }
        test("PNG parity: SysML 2 package diagram") { assertPngParity(packageScript) }

        // UML, C4, SysML 2 (BDD, STM), BPMN (process, collaboration, conversation, choreography), ERM
        listOf("01", "02", "03", "04", "30", "32", "36", "37", "39").forEach { prefix ->
            test("watermark reaches the PNG: vault example $prefix") {
                val extracted = cli(script = vaultScript(prefix)).extracted
                val plain = shared(extracted = extracted, format = RenderFormat.PNG).shouldBeInstanceOf<RenderOutput.Png>()
                val marked =
                    shared(extracted = extracted, format = RenderFormat.PNG, watermark = true).shouldBeInstanceOf<RenderOutput.Png>()
                plain.bytes.contentEquals(marked.bytes) shouldBe false
            }
        }

        val blueprintWithLayout =
            """
            import dev.kuml.blueprint.dsl.blueprint
            import dev.kuml.blueprint.model.Sentiment
            blueprint(name = "Service") {
                phase(name = "Request") { customer(name = "Fills in", sentiment = Sentiment.NEUTRAL) }
                blueprintDiagram(name = "Blueprint") { layout { wrapColumns = 3 } }
            }
            """.trimIndent()

        fun codes(findings: List<dev.kuml.layout.bridge.LayoutSpecFinding>) = findings.map { it.code to it.message }

        test("layout findings are the ones of kuml render, in every format") {
            val expected = cli(script = blueprintWithLayout)
            val findings = codes(expected.outcome.layoutFindings)
            findings.shouldNotBeEmpty()
            listOf(RenderFormat.SVG, RenderFormat.PNG, RenderFormat.LATEX).forEach { format ->
                codes(shared(extracted = expected.extracted, format = format).layoutFindings) shouldBe findings
            }
        }

        test("an unreachable layout option is reported like in kuml render") {
            val expected = cli(script = ermRight.replace("direction = Right", "aspectRatio = 3.0"))
            val findings = codes(expected.outcome.layoutFindings)
            findings.shouldNotBeEmpty()
            codes(shared(extracted = expected.extracted).layoutFindings) shouldBe findings
        }

        test("without a layout block there are no findings") {
            shared(extracted = cli(script = packageScript).extracted).layoutFindings.shouldBeEmpty()
        }
    })
