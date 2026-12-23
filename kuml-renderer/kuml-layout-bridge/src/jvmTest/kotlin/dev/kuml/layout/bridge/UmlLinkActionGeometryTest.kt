package dev.kuml.layout.bridge

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.bridge.uml.UmlLinkActionGeometry
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlLinkEndData
import dev.kuml.uml.isAssociationAction
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe

/** Wave D6: keywords, attributes, title lines and sizes of the four association actions. */
class UmlLinkActionGeometryTest :
    FunSpec({
        fun node(
            id: String,
            kind: UmlActivityNodeKind,
            name: String = "",
            association: String = "Places",
            ends: List<UmlLinkEndData> = emptyList(),
        ) = UmlActivityNode(id = id, name = name, kind = kind, associationName = association, linkEnds = ends)

        test("keywords and data attributes per kind") {
            UmlActivityNodeKind.entries.filter { it.isAssociationAction }.map { UmlLinkActionGeometry.keyword(it) } shouldBe
                listOf("«readLink»", "«createLink»", "«destroyLink»", "«clearAssociation»")
            UmlActivityNodeKind.entries.filter { it.isAssociationAction }.map { UmlLinkActionGeometry.dataAttribute(it) } shouldBe
                listOf("read-link", "create-link", "destroy-link", "clear-association")
            UmlLinkActionGeometry.keyword(UmlActivityNodeKind.ACTION) shouldBe ""
            UmlLinkActionGeometry.dataAttribute(UmlActivityNodeKind.ACTION) shouldBe ""
        }

        test("title lines and the link ends attribute") {
            val n =
                node(
                    "c",
                    UmlActivityNodeKind.CREATE_LINK,
                    ends =
                        listOf(
                            UmlLinkEndData(endName = "order", valuePinId = "c.order", positionPinId = "c.order.insertAt"),
                            UmlLinkEndData(endName = "customer", valuePinId = "c.customer", isReplaceAll = true),
                        ),
                )
            UmlLinkActionGeometry.titleLines(n) shouldBe listOf("Places {customer: replaceAll}")
            UmlLinkActionGeometry.titleLines(n.copy(name = "Place")) shouldBe listOf("Place", "Places {customer: replaceAll}")
            UmlLinkActionGeometry.linkEndsAttribute(n) shouldBe "order=c.order@c.order.insertAt;customer=c.customer!replaceAll"
            UmlLinkActionGeometry.associationAttribute(n.copy(associationName = "x".repeat(500))).length shouldBe 500
        }

        test("the size is the action size plus the keyword band and one line per extra body line") {
            val plain = UmlActivityNode(id = "a", name = "x", kind = UmlActivityNodeKind.ACTION)
            val clear = node("r", UmlActivityNodeKind.CLEAR_ASSOCIATION)
            val named = node("n", UmlActivityNodeKind.READ_LINK, name = "Look up", ends = listOf(UmlLinkEndData(endName = "customer")))
            val long = node("l", UmlActivityNodeKind.CLEAR_ASSOCIATION, association = "A".repeat(150))
            val provider =
                UmlContentSizeProvider(
                    diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = listOf(plain, clear, named, long)),
                )
            val base = provider.sizeOf(elementId = "a", elementKind = "UmlActivityNode")
            val c = provider.sizeOf(elementId = "r", elementKind = "UmlActivityNode")
            val n = provider.sizeOf(elementId = "n", elementKind = "UmlActivityNode")
            val l = provider.sizeOf(elementId = "l", elementKind = "UmlActivityNode")
            c.height shouldBe base.height + UmlLinkActionGeometry.KEYWORD_BAND
            n.height shouldBe base.height + UmlLinkActionGeometry.KEYWORD_BAND + UmlLinkActionGeometry.EXTRA_LINE
            c.width shouldBeGreaterThanOrEqual base.width
            // A long association name widens the node (the label is shortened to 120 characters, so the width is bounded).
            l.width shouldBeGreaterThanOrEqual c.width
        }
    })
