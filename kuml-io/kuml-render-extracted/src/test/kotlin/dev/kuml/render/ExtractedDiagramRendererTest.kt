package dev.kuml.render

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.renderer.theme.core.ThemeRegistry
import dev.kuml.uml.dsl.attribute
import dev.kuml.uml.dsl.classOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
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
    })
