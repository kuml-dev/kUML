package dev.kuml.io.svg.uml

import dev.kuml.core.dsl.compositeStructureDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.bridge.UmlCollaborationUseGeometry
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.dsl.PartsLayout
import dev.kuml.uml.dsl.attribute
import dev.kuml.uml.dsl.classOf
import dev.kuml.uml.dsl.collaboration
import dev.kuml.uml.dsl.collaborationUse
import dev.kuml.uml.dsl.component
import dev.kuml.uml.dsl.interfaceOf
import dev.kuml.uml.dsl.part
import dev.kuml.uml.dsl.port
import dev.kuml.uml.dsl.representation
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0045: the collaboration use band through DSL, size provider, ELK and the SVG renderer. */
class UmlCollaborationUseSvgTest :
    FunSpec(body = {
        fun layoutOf(diagram: KumlDiagram) =
            DiagramLayoutSetup.derive(diagram = diagram).layout(diagram = diagram, engine = ElkLayoutEngine()).result

        fun render(
            diagram: KumlDiagram,
            sample: String,
        ): String {
            val svg = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layoutOf(diagram), theme = PlainTheme())
            SampleOutput.write(filename = "uml-collaboration-use/$sample.svg", content = svg)
            return svg
        }

        fun height(
            svg: String,
            id: String,
        ): Float {
            val rect = Regex("<g id=\"$id\"[^>]*>\\s*(<rect[^>]*>)").find(svg)!!.groupValues[1]
            return Regex(" height=\"([^\"]+)\"").find(rect)!!.groupValues[1].toFloat()
        }

        fun width(
            svg: String,
            id: String,
        ): Float {
            val rect = Regex("<g id=\"$id\"[^>]*>\\s*(<rect[^>]*>)").find(svg)!!.groupValues[1]
            return Regex(" width=\"([^\"]+)\"").find(rect)!!.groupValues[1].toFloat()
        }

        fun diagram(
            withUse: Boolean = true,
            row: Boolean = false,
        ) = compositeStructureDiagram(name = "Uses") {
            val auth =
                collaboration(name = "Authentication") {
                    role(name = "client", type = "User")
                    role(name = "server", type = "Host")
                }
            classOf(name = "System") {
                attribute(name = "user", type = "User")
                part(name = "first", type = "Host")
                part(name = "host", type = "Host")
                if (row) partsLayout(PartsLayout.ROW)
                if (withUse) {
                    collaborationUse(name = "login", type = auth) {
                        bind(role = "server", to = "host")
                        bind(role = "client", to = "user")
                    }
                    representation(name = "login")
                }
            }
        }

        test("the band draws a dashed ellipse, the head, the represents line and the line to the last part") {
            val svg = render(diagram(), "column")
            svg shouldContain "class=\"kuml-collaboration kuml-collaboration-use\""
            svg shouldContain "stroke-dasharray=\"4 4\""
            svg shouldContain "login : Authentication"
            svg shouldContain "«represents»"
            Regex("<line [^>]*kuml-collaboration-use").containsMatchIn(svg) shouldBe true
            svg shouldContain "client -&gt; user"
            svg shouldNotContain "server -&gt; host" // drawn as the line, with the role name beside it
        }

        test("the row layout falls back to text lines for every binding") {
            val svg = render(diagram(row = true), "row")
            svg shouldContain "server -&gt; host"
            svg shouldContain "client -&gt; user"
            Regex("<line [^>]*kuml-collaboration-use").containsMatchIn(svg) shouldBe false
        }

        test("the frame grows with a use and does not without one") {
            val with = render(diagram(), "with")
            val without = render(diagram(withUse = false), "without")
            height(with, "System") shouldBeGreaterThan height(without, "System")
            width(with, "System") shouldBeGreaterThan 0f
        }

        test("interface and component draw a band; a collaboration as owner draws none and does not fail") {
            val d =
                compositeStructureDiagram(name = "Mixed") {
                    interfaceOf(name = "Api") {
                        attribute(name = "key", type = "String")
                        collaborationUse(name = "u", type = "Auth") { bind(role = "client", to = "key") }
                    }
                    component(name = "Comp") {
                        port(name = "p")
                        collaborationUse(name = "v", type = "Auth") { bind(role = "client", to = "p") }
                    }
                    collaboration(name = "Auth") {
                        role(name = "client", type = "User")
                        collaborationUse(name = "inner", type = "Auth")
                    }
                }
            val svg = render(d, "mixed")
            svg shouldContain "u : Authentication".replace("Authentication", "Auth")
            svg shouldContain "v : Auth"
            svg shouldContain "client -&gt; key"
            svg shouldContain "client -&gt; p"
            svg shouldNotContain "inner : Auth"
        }

        test("size provider and renderer share one geometry: the reserved band height is the drawn growth") {
            val withUse = diagram()
            val bare = diagram(withUse = false)
            val sizeWith = UmlContentSizeProvider(diagram = withUse).sizeOf(elementId = "System", elementKind = "class")
            val sizeBare = UmlContentSizeProvider(diagram = bare).sizeOf(elementId = "System", elementKind = "class")
            val collaborations = withUse.elements.filterIsInstance<UmlCollaboration>().associateBy { it.id }
            val items =
                UmlCollaborationUseGeometry.items(
                    owner = withUse.elements.filterIsInstance<UmlClass>().single(),
                    collaborations = collaborations,
                )
            (sizeWith.height - sizeBare.height) shouldBe UmlCollaborationUseGeometry.bandHeight(items)
        }
    })
