package dev.kuml.layout.bridge

import dev.kuml.core.model.layout.LayoutCodes
import dev.kuml.core.model.layout.LayoutFlow
import dev.kuml.core.model.layout.LayoutSpec
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EndpointRef
import dev.kuml.layout.GroupId
import dev.kuml.layout.LayoutEdge
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.LayoutGroup
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutNode
import dev.kuml.layout.NodeId
import dev.kuml.layout.Size
import dev.kuml.layout.elk.ElkLayoutEngine
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/**
 * UML-0020: `KUML-LAYOUT-W001` must only name options the author set, never the automatic `wrapColumns`.
 * Neutral case: a package with a wide layer (seven specialisations) and a note edge that leaves the package.
 */
class UmlClassAutoWrapNoEffectFindingTest :
    FunSpec({
        val pkg = GroupId("pkg")
        val members = listOf("g") + (1..7).map { "s$it" }
        val graph =
            LayoutGraph(
                nodes =
                    members.map { LayoutNode(id = NodeId(it), intrinsicSize = Size(width = 120f, height = 60f), groupId = pkg) } +
                        LayoutNode(id = NodeId("note"), intrinsicSize = Size(width = 120f, height = 60f)),
                edges =
                    (1..7).map {
                        LayoutEdge(
                            id = EdgeId("gen::$it"),
                            source = EndpointRef(nodeId = NodeId("s$it")),
                            target = EndpointRef(nodeId = NodeId("g")),
                        )
                    } +
                        LayoutEdge(
                            id = EdgeId("anchor"),
                            source = EndpointRef(nodeId = NodeId("note")),
                            target = EndpointRef(nodeId = NodeId("s1")),
                        ),
                groups = listOf(LayoutGroup(id = pkg, layoutAsCompound = true)),
            )

        fun run(spec: LayoutSpec?) =
            LayoutSpecRunner.layout(
                engine = ElkLayoutEngine(),
                graph = graph,
                hints = LayoutHints(),
                spec = spec,
                kind = SpecDiagramKind.UML_CLASS,
            )

        fun noEffect(spec: LayoutSpec?) = run(spec).findings.filter { it.code == LayoutCodes.NO_EFFECT }

        // widest layer = 7 specialisations, so the automatic value is ceil(sqrt(7)) = 3
        val autoColumns = 3

        test("without a layout spec the automatic wrap reports no W001") {
            noEffect(null).shouldBeEmpty()
        }

        test("an explicit wrapColumns inside a package reports exactly one W001") {
            val findings = noEffect(LayoutSpec(wrapColumns = autoColumns))
            findings shouldHaveSize 1
            findings.single().message shouldContain "wrap_columns"
        }

        test("the layout without a spec equals the layout with the automatic value set explicitly") {
            run(null).result shouldBe run(LayoutSpec(wrapColumns = autoColumns)).result
        }

        test("a spec that only sets the direction reports no wrap W001") {
            noEffect(LayoutSpec(direction = LayoutFlow.Down)).shouldBeEmpty()
        }
    })
