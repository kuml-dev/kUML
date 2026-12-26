package dev.kuml.render

import dev.kuml.blueprint.dsl.blueprint
import dev.kuml.blueprint.model.Sentiment
import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.erm.dsl.ermModel
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.layout.bridge.LayoutSpecFinding
import dev.kuml.renderer.theme.core.ThemeRegistry
import dev.kuml.uml.dsl.attribute
import dev.kuml.uml.dsl.classOf
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf

class ExtractedDiagramRendererTest :
    FunSpec({
        ExtractedDiagramRenderer.ensureRegistries()
        val extracted =
            ExtractedDiagram.Uml(
                diagram =
                    classDiagram(name = "Probe") {
                        classOf(name = "Alpha") { attribute(name = "id", type = "String") }
                    },
            )
        val theme = checkNotNull(ThemeRegistry.get("kuml"))

        test("RenderFormat.parse is case-insensitive and rejects unknown names") {
            RenderFormat.parse("SVG") shouldBe RenderFormat.SVG
            RenderFormat.parse("latex") shouldBe RenderFormat.LATEX
            RenderFormat.parse("gif") shouldBe null
        }

        test("ensureRegistries is idempotent") {
            ExtractedDiagramRenderer.ensureRegistries()
            ExtractedDiagramRenderer.ensureRegistries()
            ThemeRegistry.names().contains("kuml") shouldBe true
        }

        test("UML renders to svg, png and latex") {
            val svg = ExtractedDiagramRenderer.render(extracted = extracted, request = RenderRequest(theme = theme))
            val svgOut = svg.shouldBeInstanceOf<RenderOutput.Svg>()
            svgOut.svg shouldContain "<svg"
            (svgOut.layoutResult != null) shouldBe true // the layout is exposed for UML (web node geometry)

            val png =
                ExtractedDiagramRenderer.render(
                    extracted = extracted,
                    request = RenderRequest(theme = theme, format = RenderFormat.PNG),
                )
            png.shouldBeInstanceOf<RenderOutput.Png>().bytes.take(4) shouldBe
                listOf(0x89.toByte(), 0x50.toByte(), 0x4E.toByte(), 0x47.toByte())

            val tex =
                ExtractedDiagramRenderer.render(
                    extracted = extracted,
                    request = RenderRequest(theme = theme, format = RenderFormat.LATEX),
                )
            tex.shouldBeInstanceOf<RenderOutput.Latex>().tex shouldContain "tikz"
        }

        test("supportedFormats lists all formats for UML") {
            ExtractedDiagramRenderer.supportedFormats(extracted = extracted) shouldBe RenderFormat.entries
            ExtractedDiagramRenderer.latexUnsupportedReason(extracted = extracted) shouldBe null
        }

        val brokenErm =
            ermModel(name = "Broken") {
                entity(name = "A") { }
                diagram(name = "D")
            }

        test("ERM structural errors block by default and render on opt-in") {
            val extractedErm = ExtractedDiagram.Erm(model = brokenErm, diagram = brokenErm.diagrams.first())
            shouldThrow<RenderUnsupportedException> {
                ExtractedDiagramRenderer.render(extracted = extractedErm, request = RenderRequest(theme = theme))
            }.message!! shouldContain "[ERM ERROR]"
            ExtractedDiagramRenderer
                .render(extracted = extractedErm, request = RenderRequest(theme = theme, blockOnErmErrors = false))
                .shouldBeInstanceOf<RenderOutput.Svg>()
                .svg shouldContain "<svg"
        }

        test("Blueprint is drawn without theme by default and with it on opt-in") {
            val model =
                blueprint(name = "Service") {
                    phase(name = "Request") { customer(name = "Fills in", sentiment = Sentiment.NEUTRAL) }
                    blueprintDiagram(name = "Blueprint") {}
                }
            val extractedBlueprint = ExtractedDiagram.Blueprint(model = model, diagram = model.diagrams.first())

            fun svg(themeBlueprint: Boolean): String =
                ExtractedDiagramRenderer
                    .render(extracted = extractedBlueprint, request = RenderRequest(theme = theme, themeBlueprint = themeBlueprint))
                    .shouldBeInstanceOf<RenderOutput.Svg>()
                    .svg
            // The grid has no theme comment; the default is what the themeless overload (the CLI) draws.
            svg(false) shouldBe KumlSvgRenderer.toSvg(model = model, diagram = model.diagrams.first())
            svg(true) shouldBe KumlSvgRenderer.toSvg(model = model, diagram = model.diagrams.first(), theme = theme)
            svg(true) shouldNotBe svg(false)
        }

        test("diagnosticLines marks UI warnings, notes and layout findings") {
            val out =
                RenderOutput.Svg(
                    svg = "<svg/>",
                    notes = listOf("one screen", "[UI-1] careful"),
                    warningNotes = listOf("[UI-1] careful"),
                    layoutFindings =
                        listOf(
                            LayoutSpecFinding(code = "L1", message = "m1"),
                            LayoutSpecFinding(code = "L2", message = "m2", isError = true),
                        ),
                )
            out.diagnosticLines() shouldBe
                listOf(
                    "[kuml] NOTE one screen",
                    "[kuml] WARNING [UI-1] careful",
                    "[kuml] WARNING [L1] m1",
                    "[kuml] ERROR [L2] m2",
                )
            extracted.displayName shouldBe "Probe"
        }
    })
