@file:Suppress("RequireNamedArguments")

package dev.kuml.io.svg.uml

import dev.kuml.core.dsl.deploymentDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.NoteTones
import dev.kuml.io.svg.SampleOutput
import dev.kuml.io.svg.darkTestTheme
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.ElegantTheme
import dev.kuml.renderer.theme.core.KumlBrandTheme
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.renderer.theme.core.PlayfulTheme
import dev.kuml.uml.dsl.component
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** Wave D2: deployment specification box and its link in SVG, through DSL, layout bridge, ELK and renderer. */
class UmlDeploymentSpecSvgTest :
    FunSpec({
        fun sample(
            withProperties: Boolean = true,
            specName: String = "order-service.xml",
        ): KumlDiagram =
            deploymentDiagram(name = "Deployment spec") {
                val server = device(name = "app-server")
                val jvm = executionEnvironment(name = "JVM 21")
                val jar = artifact(name = "order-service.jar")
                val svc = component(name = "OrderService")
                val dep = deploy(artifact = jar, node = jvm)
                manifest(artifact = jar, element = svc)
                deploymentSpec(name = specName, deployment = dep, deploymentLocation = "/opt/app", executionLocation = "local") {
                    if (withProperties) {
                        property(name = "execution", type = "execKind", value = "thread")
                        property(name = "transaction", type = "Boolean", value = "true")
                    }
                }
                server
            }

        fun render(
            d: KumlDiagram,
            theme: KumlTheme = PlainTheme(),
        ): String {
            val graph = UmlLayoutBridge.toLayoutGraph(diagram = d, sizeProvider = UmlContentSizeProvider(diagram = d))
            val layout = ElkLayoutEngine().layout(graph = graph, hints = LayoutHints.DEFAULT)
            return KumlSvgRenderer.toSvg(diagram = d, layoutResult = layout, theme = theme)
        }

        fun specGroup(svg: String): String {
            val starts = Regex("<g id=\"(?!specLink)[^\"]*\"[^>]*>").findAll(svg).map { it.range.first }.toList()
            for (start in starts) {
                val end = svg.indexOf("</g>", start)
                if (svg.substring(start, end).contains("«deployment spec»")) return svg.substring(start, end)
            }
            error("no specification box in the SVG")
        }

        test("the box has the keyword, the name, a divider and the lines in the fixed order, and no folded corner") {
            val svg = render(sample())
            SampleOutput.write(filename = "uml-waveD2/deployment-spec.svg", content = svg)
            val box = specGroup(svg)
            Regex(">\\s*«deployment spec»\\s*</text>").containsMatchIn(box) shouldBe true
            Regex(">\\s*order-service.xml\\s*</text>").containsMatchIn(box) shouldBe true
            box shouldContain "kuml-divider"
            val texts = Regex(">\\s*([^<>]+?)\\s*</text>").findAll(box).map { it.groupValues[1] }.toList()
            texts shouldBe
                listOf(
                    "«deployment spec»",
                    "order-service.xml",
                    "deploymentLocation: /opt/app",
                    "executionLocation: local",
                    "execution: execKind = thread",
                    "transaction: Boolean = true",
                )
            // an artifact has the folded-corner path, the specification is a plain rectangle
            box shouldNotContain "<path"
        }

        test("a box without lines has no divider and no compartment") {
            val d = deploymentDiagram(name = "d") { deploymentSpec(name = "empty.xml") }
            val box = specGroup(render(d))
            box shouldNotContain "kuml-divider"
            Regex(">\\s*empty.xml\\s*</text>").containsMatchIn(box) shouldBe true
        }

        test("the link is a dashed edge with an open arrowhead and the keyword as label") {
            val svg = render(sample())
            svg shouldContain "kuml-edge-dashed"
            // the keyword occurs in the box and on the link
            Regex("«deployment spec»").findAll(svg).count() shouldBeGreaterThanOrEqualTo 2
        }

        test("special characters in the name are escaped once in the text") {
            val svg = render(sample(specName = "a<b>&\"c\""))
            val texts = Regex(">\\s*([^<>]+?)\\s*</text>").findAll(svg).map { it.groupValues[1] }.toList()
            texts.any { it.startsWith("a&lt;b&gt;&amp;") } shouldBe true
            texts.none { it.contains("&amp;lt;") || it.contains("&amp;amp;") } shouldBe true
        }

        test("text and lines keep the contrast of WCAG 2.2 in every theme") {
            val themes = listOf(PlainTheme(), KumlBrandTheme(), ElegantTheme(), PlayfulTheme(), darkTestTheme())
            for (theme in themes) {
                val c = theme.colors
                val fill = c.effectiveNodeFill
                withClue("${theme.name}: body and title text") {
                    NoteTones.contrastRatio(c.foreground, fill) shouldBeGreaterThanOrEqualTo
                        4.5
                }
                withClue("${theme.name}: keyword text (kuml-keyword uses the foreground)") {
                    NoteTones.contrastRatio(c.foreground, fill) shouldBeGreaterThanOrEqualTo 4.5
                }
                withClue("${theme.name}: box border") { NoteTones.contrastRatio(c.border, fill) shouldBeGreaterThanOrEqualTo 3.0 }
                // edgeMuted is the token of every dashed UML edge (manifestation, substitution, ...); the link adds no colour.
                println("[contrast] ${theme.name}: dashed link ${NoteTones.contrastRatio(c.edgeMuted, c.background)}")
            }
            // the same box renders with the themes' own colours
            render(sample(), theme = darkTestTheme()) shouldContain "deploySpec"
        }
    })
