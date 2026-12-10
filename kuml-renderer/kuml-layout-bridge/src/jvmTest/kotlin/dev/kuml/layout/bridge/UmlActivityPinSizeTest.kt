package dev.kuml.layout.bridge

import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.LayoutDirection
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.shouldBe

/** UML-0074: an action box grows with its pins; an action without pins keeps the old size. */
class UmlActivityPinSizeTest :
    FunSpec({
        fun sizeOf(node: UmlActivityNode) =
            UmlContentSizeProvider(
                diagram = KumlDiagram(name = "D", elements = listOf(node)),
                layoutDirection = LayoutDirection.TopToBottom,
            ).sizeOf(elementId = node.id, elementKind = "UmlActivityNode")

        fun pins(
            count: Int,
            direction: UmlPinDirection,
            name: String = "p",
        ) = List(count) { UmlPin(id = "a.$direction$it", name = "$name$it", direction = direction) }

        fun action(pins: List<UmlPin> = emptyList()) =
            UmlActivityNode(id = "a", name = "Act", kind = UmlActivityNodeKind.ACTION, pins = pins)

        test("without pins the size is the old 160 x 60") {
            val size = sizeOf(action())
            size.width shouldBe UmlLayoutBridge.ACTIVITY_ACTION_WIDTH
            size.height shouldBe UmlLayoutBridge.ACTIVITY_ACTION_HEIGHT
        }

        test("a few pins keep the height, many pins grow it by one pitch per extra row") {
            sizeOf(action(pins(2, UmlPinDirection.IN))).height shouldBe UmlLayoutBridge.ACTIVITY_ACTION_HEIGHT
            val five = sizeOf(action(pins(5, UmlPinDirection.IN) + pins(2, UmlPinDirection.OUT)))
            five.height shouldBe 2f * UmlPin.EDGE_PAD + 4f * UmlPin.PITCH
            val six = sizeOf(action(pins(6, UmlPinDirection.OUT)))
            (six.height - five.height) shouldBe UmlPin.PITCH
        }

        test("long pin labels widen the box") {
            val plain = sizeOf(action())
            val wide =
                sizeOf(
                    action(
                        pins(1, UmlPinDirection.IN, name = "averyveryverylongpinname") +
                            pins(1, UmlPinDirection.OUT, name = "anotherlongpinlabel"),
                    ),
                )
            wide.width shouldBeGreaterThan plain.width
        }

        test("more than 32 pins are not all measured") {
            val capped = sizeOf(action(pins(UmlPin.MAX_PER_ACTION, UmlPinDirection.IN)))
            val over = sizeOf(action(pins(UmlPin.MAX_PER_ACTION + 20, UmlPinDirection.IN)))
            over.height shouldBe capped.height
        }
    })
