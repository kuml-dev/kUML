package dev.kuml.layout.bridge

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.bridge.uml.UmlSimpleActionGeometry
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe

/** Wave D3: keywords, title lines and sizes of the six simple actions. */
class UmlSimpleActionGeometryTest :
    FunSpec({
        test("keywords and data attributes per kind") {
            UmlActivityNodeKind.entries
                .dropLast(12)
                .takeLast(6)
                .map { UmlSimpleActionGeometry.keyword(it) } shouldBe
                listOf("«create»", "«destroy»", "«readSelf»", "«value»", "«raise»", "«broadcast»")
            UmlSimpleActionGeometry.keyword(UmlActivityNodeKind.ACTION) shouldBe ""
            UmlSimpleActionGeometry.dataAttribute(UmlActivityNodeKind.BROADCAST_SIGNAL) shouldBe "broadcast-signal"
        }

        test("title lines: the payload stands in for an empty name, and follows an own name that differs") {
            val blank = UmlActivityNode(id = "c", name = "", kind = UmlActivityNodeKind.CREATE_OBJECT, classifierName = "Order")
            UmlSimpleActionGeometry.titleLines(node = blank, activitiesById = emptyMap()) shouldBe listOf("Order")
            UmlSimpleActionGeometry.titleLines(node = blank.copy(name = "Make"), activitiesById = emptyMap()) shouldBe
                listOf("Make", "Order")
            val flags =
                UmlActivityNode(
                    id = "d",
                    name = "",
                    kind = UmlActivityNodeKind.DESTROY_OBJECT,
                    isDestroyLinks = true,
                    isDestroyOwnedObjects = true,
                )
            UmlSimpleActionGeometry.flagLine(flags) shouldBe "{destroyLinks, destroyOwnedObjects}"
            UmlSimpleActionGeometry.flagLine(flags.copy(isDestroyOwnedObjects = false)) shouldBe "{destroyLinks}"
            UmlSimpleActionGeometry.flagLine(flags.copy(isDestroyLinks = false, isDestroyOwnedObjects = false)) shouldBe null
        }

        test("the size is the action size plus the keyword band and one line per extra body line") {
            val plain = UmlActivityNode(id = "a", name = "x", kind = UmlActivityNodeKind.ACTION)
            val read = UmlActivityNode(id = "r", name = "x", kind = UmlActivityNodeKind.READ_SELF)
            val destroy =
                UmlActivityNode(id = "d", name = "x", kind = UmlActivityNodeKind.DESTROY_OBJECT, isDestroyLinks = true)
            val provider =
                UmlContentSizeProvider(
                    diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = listOf(plain, read, destroy)),
                )
            val base = provider.sizeOf(elementId = "a", elementKind = "UmlActivityNode")
            val r = provider.sizeOf(elementId = "r", elementKind = "UmlActivityNode")
            val d = provider.sizeOf(elementId = "d", elementKind = "UmlActivityNode")
            r.height shouldBe base.height + UmlSimpleActionGeometry.KEYWORD_BAND
            d.height shouldBe base.height + UmlSimpleActionGeometry.KEYWORD_BAND + UmlSimpleActionGeometry.EXTRA_LINE
            r.width shouldBeGreaterThanOrEqual base.width
        }
    })
