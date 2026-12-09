package dev.kuml.layout.bridge

import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.layout.Size
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0053 (wave 32): the layout graph of an n-ary association is one diamond node plus one edge per visible end. */
class UmlNaryAssociationBridgeTest :
    FunSpec({
        val fixed = SizeProvider { _, _ -> Size(width = 140f, height = 60f) }

        fun classes(count: Int) = (1..count).map { UmlClass(id = "C$it", name = "C$it") }

        fun nary(
            id: String,
            count: Int,
        ) = UmlAssociation(id = id, ends = (1..count).map { UmlAssociationEnd(typeId = "C$it") })

        fun graph(elements: List<KumlElement>) =
            UmlLayoutBridge.toLayoutGraph(diagram = KumlDiagram(name = "D", elements = elements), sizeProvider = fixed)

        test("diamond size: 32 up to four ends, 8 more per end, at most 48") {
            listOf(3, 4, 5, 6, 7, 12, 32).map { UmlLayoutBridge.naryDiamondSize(it) } shouldBe
                listOf(32f, 32f, 40f, 48f, 48f, 48f, 48f)
            val g = graph(classes(5) + nary("A", 5))
            g.nodes.single { it.id.value == "A#nary" }.intrinsicSize shouldBe Size(width = 40f, height = 40f)
        }

        test("one edge per end, indexed by the model position, no element edge under the association ID") {
            val g = graph(classes(3) + nary("A", 3))
            g.nodes.map { it.id.value } shouldBe listOf("C1", "C2", "C3", "A#nary")
            g.edges.map { it.id.value } shouldBe listOf("A#end0", "A#end1", "A#end2")
            g.edges.all { it.target.nodeId.value == "A#nary" } shouldBe true
            g.edges.map { it.source.nodeId.value } shouldBe listOf("C1", "C2", "C3")
        }

        test("an end whose classifier is not a node is dropped but the index stays; one visible end draws nothing") {
            val assoc = UmlAssociation(id = "A", ends = listOf("C1", "Ghost", "C2").map { UmlAssociationEnd(typeId = it) })
            val g = graph(classes(2) + assoc)
            g.edges.map { it.id.value } shouldBe listOf("A#end0", "A#end2")
            g.nodes.single { it.id.value == "A#nary" }.intrinsicSize shouldBe Size(width = 32f, height = 32f)

            val lonely = UmlAssociation(id = "L", ends = listOf("C1", "G1", "G2").map { UmlAssociationEnd(typeId = it) })
            val g2 = graph(classes(1) + lonely)
            g2.nodes.map { it.id.value } shouldBe listOf("C1")
            g2.edges shouldBe emptyList()
        }

        test("the same classifier at two ends gives two edges") {
            val assoc = UmlAssociation(id = "A", ends = listOf("C1", "C1", "C2").map { UmlAssociationEnd(typeId = it) })
            graph(classes(2) + assoc).edges.map { it.id.value } shouldBe listOf("A#end0", "A#end1", "A#end2")
        }

        test("ends are capped at 32") {
            val g = graph(classes(40) + nary("A", 40))
            g.edges.size shouldBe 32
        }

        test("binary associations are unchanged by the n-ary support") {
            val binary = UmlAssociation(id = "B", ends = listOf("C1", "C2").map { UmlAssociationEnd(typeId = it) })
            val without = graph(classes(3) + binary)
            val with = graph(classes(3) + binary + nary("A", 3))
            with.edges.filter { it.id.value == "B" } shouldBe without.edges
            with.nodes.take(3) shouldBe without.nodes
            without.nodes.none { it.id.value.endsWith("#nary") } shouldBe true
        }
    })
