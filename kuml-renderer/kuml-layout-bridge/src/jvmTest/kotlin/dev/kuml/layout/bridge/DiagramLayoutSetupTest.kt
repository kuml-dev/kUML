package dev.kuml.layout.bridge

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.layout.LayoutFlow
import dev.kuml.core.model.layout.LayoutMetaKeys
import dev.kuml.core.model.layout.LayoutSpec
import dev.kuml.layout.LayoutDirection
import dev.kuml.layout.Spacing
import dev.kuml.uml.UmlGeneralizationSet
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class DiagramLayoutSetupTest :
    FunSpec({

        fun diagram(
            type: DiagramType = DiagramType.CLASS,
            metadata: Map<String, KumlMetaValue> = emptyMap(),
            layout: LayoutSpec? = null,
        ) = KumlDiagram(name = "m", type = type, elements = emptyList(), metadata = metadata, layout = layout)

        test("mergeEdges metadata becomes a hint") {
            val metadata = mapOf(LayoutMetaKeys.MERGE_EDGES to KumlMetaValue.Flag(true))
            DiagramLayoutSetup.derive(diagram = diagram(metadata = metadata)).hints.mergeEdges shouldBe true
            DiagramLayoutSetup.derive(diagram = diagram()).hints.mergeEdges shouldBe false
        }

        test("state machines get the wide spacing") {
            DiagramLayoutSetup.derive(diagram = diagram(DiagramType.STATE)).hints.spacing shouldBe
                Spacing(nodeToNode = 110f, edgeToEdge = 56f, groupPadding = 28f, layerToLayer = 130f)
        }

        test("only sequence diagrams preserve the node order") {
            DiagramLayoutSetup.derive(diagram = diagram(DiagramType.SEQUENCE)).hints.preserveNodeOrder shouldBe true
            DiagramLayoutSetup.derive(diagram = diagram()).hints.preserveNodeOrder shouldBe false
        }

        test("engine priority is override, then metadata, then ELK") {
            val metadata = mapOf(LayoutMetaKeys.ENGINE to KumlMetaValue.Text("grid"))
            DiagramLayoutSetup.derive(diagram = diagram(metadata = metadata), engineOverride = "elk").engineId.value shouldBe "elk.layered"
            DiagramLayoutSetup.derive(diagram = diagram(metadata = metadata), engineOverride = "auto").engineId.value shouldBe "kuml.grid"
            DiagramLayoutSetup.derive(diagram = diagram()).engineId.value shouldBe "elk.layered"
        }

        test("the spec direction is left to the runner") {
            val setup = DiagramLayoutSetup.derive(diagram = diagram(layout = LayoutSpec(direction = LayoutFlow.Right)))
            setup.hints.direction shouldBe LayoutDirection.TopToBottom
        }

        test("a horizontal class diagram with a labelled generalization set gets a wider layer gap") {
            val set = UmlGeneralizationSet(id = "gset::A::category", name = "category", isDisjoint = true)

            fun gap(flow: LayoutFlow): Float =
                DiagramLayoutSetup
                    .derive(diagram = diagram(layout = LayoutSpec(direction = flow)).copy(elements = listOf(set)))
                    .hints.spacing.layerToLayer

            val base =
                DiagramLayoutSetup
                    .derive(diagram = diagram())
                    .hints.spacing.layerToLayer
            (gap(flow = LayoutFlow.Right) > 150f) shouldBe true
            gap(flow = LayoutFlow.Down).toString() shouldBe base.toString()
        }
    })
