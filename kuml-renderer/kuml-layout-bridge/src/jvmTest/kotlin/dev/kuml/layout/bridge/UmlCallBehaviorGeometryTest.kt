package dev.kuml.layout.bridge

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.NodeId
import dev.kuml.layout.Point
import dev.kuml.layout.bridge.uml.UmlCallBehaviorGeometry
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0083: the rake geometry and the size of a call behavior action (wider than an action, name from the activity). */
class UmlCallBehaviorGeometryTest :
    FunSpec({
        test("the rake of a 160 by 60 node has four fixed segments in the lower right corner") {
            UmlCallBehaviorGeometry.rakeSegments(w = 160f, h = 60f) shouldBe
                listOf(
                    Point(x = 144f, y = 40f) to Point(x = 144f, y = 52f),
                    Point(x = 138f, y = 44f) to Point(x = 150f, y = 44f),
                    Point(x = 138f, y = 44f) to Point(x = 138f, y = 52f),
                    Point(x = 150f, y = 44f) to Point(x = 150f, y = 52f),
                )
        }

        test("a hostile size gives no segments and no NaN") {
            UmlCallBehaviorGeometry.rakeSegments(w = 0f, h = 60f) shouldBe emptyList()
            UmlCallBehaviorGeometry.rakeSegments(w = Float.NaN, h = 60f) shouldBe emptyList()
            UmlCallBehaviorGeometry.rakeSegments(w = 160f, h = Float.POSITIVE_INFINITY) shouldBe emptyList()
            UmlCallBehaviorGeometry.rakeSegments(w = -5f, h = -5f) shouldBe emptyList()
        }

        fun diagram(
            callName: String,
            calledName: String = "Called",
        ): KumlDiagram {
            val called = UmlActivity(id = "called", name = calledName)
            val call = UmlActivityNode(id = "call", name = callName, kind = UmlActivityNodeKind.CALL_BEHAVIOR, calledActivityId = "called")
            val action = UmlActivityNode(id = "act", name = callName, kind = UmlActivityNodeKind.ACTION)
            return KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = listOf(called, call, action))
        }

        fun sizes(d: KumlDiagram) =
            UmlLayoutBridge
                .toLayoutGraph(
                    diagram = d,
                    sizeProvider = UmlContentSizeProvider(diagram = d),
                ).nodes
                .associate { it.id to it.intrinsicSize }

        test("a call behavior node is 24 wider than an action with the same label and not lower than 48") {
            val s = sizes(diagram(callName = "Check"))
            s.getValue(NodeId("call")).width shouldBe s.getValue(NodeId("act")).width + UmlCallBehaviorGeometry.WIDTH_EXTRA
            (s.getValue(NodeId("call")).height >= UmlCallBehaviorGeometry.MIN_HEIGHT) shouldBe true
        }

        test("a blank name is measured with the name of the called activity") {
            val long = "A very long called activity name that needs a wide box to be shown"
            val blank = sizes(diagram(callName = "", calledName = long)).getValue(NodeId("call"))
            val named = sizes(diagram(callName = long)).getValue(NodeId("call"))
            blank.width shouldBe named.width
            (blank.width > 160f + UmlCallBehaviorGeometry.WIDTH_EXTRA) shouldBe true
        }

        test("without a content-aware provider the node still gets a usable size") {
            val s =
                UmlLayoutBridge
                    .toLayoutGraph(diagram = diagram("Check"))
                    .nodes
                    .single { it.id == NodeId("call") }
                    .intrinsicSize
            (s.width >= 160f) shouldBe true
            (s.height >= UmlCallBehaviorGeometry.MIN_HEIGHT) shouldBe true
        }

        test("UML-0089: without pins the size is unchanged; with pins the height grows by the bottom strip") {
            val called = UmlActivity(id = "called", name = "Called")

            fun node(pins: List<UmlPin>) =
                UmlActivityNode(
                    id = "call",
                    name = "Check",
                    kind = UmlActivityNodeKind.CALL_BEHAVIOR,
                    calledActivityId = "called",
                    pins = pins,
                )

            fun size(pins: List<UmlPin>): dev.kuml.layout.Size {
                val d = KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = listOf(called, node(pins)))
                return sizes(d).getValue(NodeId("call"))
            }
            val plain = size(emptyList())
            plain.height shouldBe 60f
            UmlCallBehaviorGeometry.PIN_BAND_BOTTOM_RESERVE shouldBe 20f
            val one = size(listOf(UmlPin(id = "call.a", name = "a", direction = UmlPinDirection.IN)))
            one.height shouldBe 80f
            // one pin: its centre is half of the band, that is 30
            UmlCallBehaviorGeometry.pinCentres(count = 1, isInput = true, w = one.width, h = one.height) shouldBe listOf(0f to 30f)
            val four = size((0 until 4).map { UmlPin(id = "call.p$it", name = "p$it", direction = UmlPinDirection.IN) })
            four.height shouldBe (2 * UmlPin.EDGE_PAD + 3 * UmlPin.PITCH) + 20f
            val c = UmlCallBehaviorGeometry.pinCentres(count = 4, isInput = false, w = four.width, h = four.height)
            c.last().second + UmlPin.SIZE / 2f shouldBe four.height - 20f - UmlPin.EDGE_PAD + UmlPin.SIZE / 2f
            (c.last().second + UmlPin.SIZE / 2f <= four.height - 20f) shouldBe true
            c.all { it.first == four.width } shouldBe true
        }

        test("UML-0089: pinCentres is empty for a hostile box and a zero count") {
            UmlCallBehaviorGeometry.pinCentres(count = 0, isInput = true, w = 100f, h = 80f) shouldBe emptyList()
            UmlCallBehaviorGeometry.pinCentres(count = 2, isInput = true, w = Float.NaN, h = 80f) shouldBe emptyList()
            UmlCallBehaviorGeometry.pinCentres(count = 2, isInput = true, w = 100f, h = 15f) shouldBe emptyList()
            UmlCallBehaviorGeometry.pinCentres(count = 2, isInput = true, w = 100f, h = Float.POSITIVE_INFINITY) shouldBe emptyList()
        }
    })
