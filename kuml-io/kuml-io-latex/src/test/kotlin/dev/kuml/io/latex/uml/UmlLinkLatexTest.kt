package dev.kuml.io.latex.uml

import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.latex.KumlLatexRenderer
import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlLink
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

internal object UmlLinkLatexFixtures {
    fun instance(
        id: String,
        name: String,
        classifier: String = "Person",
    ) = UmlInstanceSpecification(id = id, name = name, classifierIds = listOf("Person"), classifierNames = listOf(classifier))

    fun render(
        a: UmlInstanceSpecification,
        b: UmlInstanceSpecification,
        link: UmlLink,
        options: LatexRenderOptions = LatexRenderOptions.DEFAULT,
    ): String {
        fun node(x: Float) = NodeLayout(bounds = Rect(origin = Point(x = x, y = 10f), size = Size(width = 120f, height = 60f)))
        val layout =
            LayoutResult(
                engineId = LayoutEngineId("test"),
                seed = 1L,
                canvas = Size(width = 400f, height = 100f),
                nodes = mapOf(NodeId(a.id) to node(10f), NodeId(b.id) to node(270f)),
                edges = mapOf(EdgeId(link.id) to EdgeRoute.Direct(source = Point(x = 130f, y = 40f), target = Point(x = 270f, y = 40f))),
                groups = emptyMap(),
            )
        return KumlLatexRenderer.toLatex(
            diagram = KumlDiagram(name = "o", elements = listOf(a, b, link)),
            layoutResult = layout,
            options = options,
        )
    }
}

/** UML-0073: object diagram instances and links in TikZ. */
class UmlLinkLatexTest :
    StringSpec({
        val don = UmlLinkLatexFixtures.instance(id = "don", name = "Don")
        val josh = UmlLinkLatexFixtures.instance(id = "josh", name = "Josh")
        val link =
            UmlLink(
                id = "l1",
                associationId = "",
                sourceInstanceId = "don",
                targetInstanceId = "josh",
                sourceRoleName = "father",
                targetRoleName = "son",
            )

        "a link is a bare line without any tip and carries both role names" {
            val tex = UmlLinkLatexFixtures.render(a = don, b = josh, link = link)
            tex shouldContain "\\draw[kuml-edge-link] (130.000pt, -40.000pt) -- (270.000pt, -40.000pt);"
            tex shouldContain "{father};"
            tex shouldContain "{son};"
            tex.lines().first { it.contains("\\draw[kuml-edge-link") } shouldNotContain "Stealth"
            tex shouldContain "kuml-edge-link/.style={draw=black, line width=0.6pt},"
            tex.lines().first { it.contains("kuml-edge-link/.style") } shouldNotContain "Stealth"
        }

        "a navigable link gets the open head at the target" {
            val tex = UmlLinkLatexFixtures.render(a = don, b = josh, link = link.copy(navigable = true))
            tex shouldContain "\\draw[kuml-edge-link, -{Straight Barb[length=12pt, width=10pt]}]"
        }

        "instances are drawn underlined with name and classifier" {
            val tex = UmlLinkLatexFixtures.render(a = don, b = josh, link = link)
            tex shouldContain "\\underline{Don : Person}"
            tex shouldContain "\\underline{Josh : Person}"
        }

        "an anonymous instance shows only the classifier and one without a classifier only the name" {
            val anon = UmlLinkLatexFixtures.instance(id = "don", name = "")
            val bare = UmlLinkLatexFixtures.instance(id = "josh", name = "Josh", classifier = "")
            val tex = UmlLinkLatexFixtures.render(a = anon, b = bare, link = link)
            tex shouldContain "\\underline{: Person}"
            tex shouldContain "\\underline{Josh}"
        }

        "hostile names and roles are escaped exactly once" {
            val hostile = UmlLinkLatexFixtures.instance(id = "don", name = "a_b & #1 50% \$x\$ {y} ~ ^ \\input{z}", classifier = "C_1")
            val tex =
                UmlLinkLatexFixtures.render(
                    a = hostile,
                    b = josh,
                    link = link.copy(sourceRoleName = "r_1 & #2 \\write18{x}", targetRoleName = "50% {z}"),
                )
            tex shouldNotContain "\\input{z}"
            tex shouldNotContain "\\write18{x}"
            tex shouldContain "\\underline{a\\_b \\& \\#1 50\\% "
            tex shouldContain "C\\_1}"
            tex shouldContain "r\\_1 \\& \\#2 "
        }
    })
