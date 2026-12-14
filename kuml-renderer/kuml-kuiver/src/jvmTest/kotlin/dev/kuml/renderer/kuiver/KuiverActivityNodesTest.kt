package dev.kuml.renderer.kuiver

import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.layout.bridge.uml.UmlCallBehaviorGeometry
import dev.kuml.renderer.kuiver.KuiverActivityNodes.Shape
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlState
import dev.kuml.uml.partitionLine
import dev.kuml.uml.partitionNameResolver
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class KuiverActivityNodesTest {
    private fun node(
        kind: UmlActivityNodeKind,
        name: String = "n",
        stereotypes: List<String> = emptyList(),
        pins: List<UmlPin> = emptyList(),
    ) = UmlActivityNode(id = "n1", name = name, kind = kind, stereotypes = stereotypes, pins = pins)

    private fun pin(
        id: String,
        direction: UmlPinDirection,
        name: String = id,
    ) = UmlPin(id = id, name = name, direction = direction)

    @Test
    fun `shapeOf covers all kinds and leaves the parameter node to its own composable`() {
        KuiverActivityNodes.shapeOf(kind = UmlActivityNodeKind.ACTION) shouldBe Shape.ACTION
        KuiverActivityNodes.shapeOf(kind = UmlActivityNodeKind.OBJECT) shouldBe Shape.OBJECT
        KuiverActivityNodes.shapeOf(kind = UmlActivityNodeKind.INITIAL) shouldBe Shape.INITIAL
        KuiverActivityNodes.shapeOf(kind = UmlActivityNodeKind.ACTIVITY_FINAL) shouldBe Shape.ACTIVITY_FINAL
        KuiverActivityNodes.shapeOf(kind = UmlActivityNodeKind.FLOW_FINAL) shouldBe Shape.FLOW_FINAL
        KuiverActivityNodes.shapeOf(kind = UmlActivityNodeKind.DECISION) shouldBe Shape.DIAMOND
        KuiverActivityNodes.shapeOf(kind = UmlActivityNodeKind.MERGE) shouldBe Shape.DIAMOND
        KuiverActivityNodes.shapeOf(kind = UmlActivityNodeKind.FORK) shouldBe Shape.BAR
        KuiverActivityNodes.shapeOf(kind = UmlActivityNodeKind.JOIN) shouldBe Shape.BAR
        KuiverActivityNodes.shapeOf(kind = UmlActivityNodeKind.ACTIVITY_PARAMETER) shouldBe null
    }

    @Test
    fun `a call behavior action is drawn with its own shape and a description with the shown name and called ID`() {
        KuiverActivityNodes.shapeOf(kind = UmlActivityNodeKind.CALL_BEHAVIOR) shouldBe Shape.CALL_BEHAVIOR
        val call = UmlActivityNode(id = "c", name = "", kind = UmlActivityNodeKind.CALL_BEHAVIOR, calledActivityId = "check")
        KuiverActivityNodes.description(node = call) shouldBe "call behavior action calling check"
        KuiverActivityNodes.description(
            node = call,
            activitiesById = mapOf("check" to UmlActivity(id = "check", name = "Check credit")),
        ) shouldBe
            "call behavior action Check credit calling check"
        val long = call.copy(calledActivityId = "x".repeat(5000))
        (KuiverActivityNodes.description(node = long).length < 200) shouldBe true
        // The rake the composable draws comes from the shared geometry; the drawing itself has no UI test (as in wave 47).
        UmlCallBehaviorGeometry.rakeSegments(w = 160f, h = 60f).size shouldBe 4
        UmlCallBehaviorGeometry.rakeSegments(w = Float.NaN, h = 0f) shouldBe emptyList()
    }

    @Test
    fun `partitions and weight do not change how a node is drawn or described (UML-0082, UML-0091)`() {
        val plain = node(kind = UmlActivityNodeKind.ACTION)
        val member = plain.copy(partitionIds = listOf("A.Lane"))
        KuiverActivityNodes.description(node = member) shouldBe KuiverActivityNodes.description(node = plain)
        KuiverActivityNodes.isFallback(element = member) shouldBe false
        KuiverActivityNodes.isFallback(element = UmlActivityEdge(id = "e", sourceId = "a", targetId = "b", weight = "3")) shouldBe
            KuiverActivityNodes.isFallback(element = UmlActivityEdge(id = "e", sourceId = "a", targetId = "b"))
    }

    @Test
    fun `the partition line the composable gets names the further partitions (wave 58)`() {
        val activity =
            UmlActivity(
                id = "A",
                name = "A",
                partitions = listOf(UmlActivityPartition(id = "A.a", name = "Shop"), UmlActivityPartition(id = "A.b", name = "Bank")),
            )
        val nameOf = partitionNameResolver(mapOf("A" to activity).values)
        node(kind = UmlActivityNodeKind.ACTION).copy(partitionIds = listOf("A.a", "A.b")).partitionLine(nameOf) shouldBe "(Bank)"
        node(kind = UmlActivityNodeKind.ACTION).copy(partitionIds = listOf("A.a")).partitionLine(nameOf) shouldBe null
    }

    @Test
    fun `every activity kind but the parameter is no longer a fallback`() {
        for (kind in UmlActivityNodeKind.entries) {
            KuiverActivityNodes.isFallback(element = node(kind = kind)) shouldBe (kind == UmlActivityNodeKind.ACTIVITY_PARAMETER)
        }
        KuiverActivityNodes.isFallback(element = UmlState(id = "s", name = "S")) shouldBe true
    }

    @Test
    fun `pin centres follow the SVG formula`() {
        KuiverActivityNodes.pinCentres(pins = emptyList(), w = 160f, h = 90f) shouldBe emptyList()
        // one pin: middle
        val one = KuiverActivityNodes.pinCentres(pins = listOf(pin(id = "a", direction = UmlPinDirection.IN)), w = 160f, h = 90f)
        one.map { it.centre.x to it.centre.y } shouldBe listOf(0f to 45f)
        // three input pins: 13, 45, 77
        val three = KuiverActivityNodes.pinCentres(pins = List(3) { pin(id = "i$it", direction = UmlPinDirection.IN) }, w = 160f, h = 90f)
        three.map { it.centre.y } shouldBe listOf(13f, 45f, 77f)
        // mixed: output pins sit on the right, order kept per side
        val mixed =
            KuiverActivityNodes.pinCentres(
                pins =
                    listOf(
                        pin(id = "o1", direction = UmlPinDirection.OUT),
                        pin(id = "i1", direction = UmlPinDirection.IN),
                        pin(id = "o2", direction = UmlPinDirection.OUT),
                    ),
                w = 160f,
                h = 90f,
            )
        mixed.map { it.pin.id } shouldBe listOf("i1", "o1", "o2")
        mixed.map { it.centre.x } shouldBe listOf(0f, 160f, 160f)
        mixed.map { it.centre.y } shouldBe listOf(45f, 13f, 77f)
        mixed.map { it.isInput } shouldBe listOf(true, false, false)
    }

    @Test
    fun `pin centres are capped and ignore a broken box`() {
        val many = List(1000) { pin(id = "p$it", direction = UmlPinDirection.IN) }
        KuiverActivityNodes.pinCentres(pins = many, w = 160f, h = 900f).size shouldBe UmlPin.MAX_PER_ACTION
        KuiverActivityNodes.pinCentres(pins = many, w = Float.NaN, h = 90f) shouldBe emptyList()
        KuiverActivityNodes.pinCentres(pins = many, w = 160f, h = 0f) shouldBe emptyList()
        KuiverActivityNodes.pinCentres(pins = many, w = 160f, h = Float.POSITIVE_INFINITY) shouldBe emptyList()
    }

    @Test
    fun `descriptions name the node and its pins`() {
        KuiverActivityNodes.description(node = node(kind = UmlActivityNodeKind.ACTION, name = "Pay")) shouldBe "action Pay"
        KuiverActivityNodes.description(node = node(kind = UmlActivityNodeKind.ACTION, name = "  ")) shouldBe "action"
        KuiverActivityNodes.description(node = node(kind = UmlActivityNodeKind.OBJECT, name = "Order")) shouldBe "object node Order"
        KuiverActivityNodes.description(node = node(kind = UmlActivityNodeKind.INITIAL)) shouldBe "initial node"
        KuiverActivityNodes.description(node = node(kind = UmlActivityNodeKind.ACTIVITY_FINAL)) shouldBe "activity final node"
        KuiverActivityNodes.description(node = node(kind = UmlActivityNodeKind.FLOW_FINAL)) shouldBe "flow final node"
        KuiverActivityNodes.description(node = node(kind = UmlActivityNodeKind.DECISION, name = "ok?")) shouldBe "decision node ok?"
        KuiverActivityNodes.description(node = node(kind = UmlActivityNodeKind.DECISION, name = "")) shouldBe "decision node"
        KuiverActivityNodes.description(node = node(kind = UmlActivityNodeKind.MERGE)) shouldBe "merge node"
        KuiverActivityNodes.description(node = node(kind = UmlActivityNodeKind.FORK)) shouldBe "fork node"
        KuiverActivityNodes.description(node = node(kind = UmlActivityNodeKind.JOIN)) shouldBe "join node"
        KuiverActivityNodes.description(node = node(kind = UmlActivityNodeKind.ACTION, name = "A", stereotypes = listOf("x", "y"))) shouldBe
            "action A «x, y»"
        KuiverActivityNodes.description(
            node =
                node(
                    kind = UmlActivityNodeKind.ACTION,
                    name = "A",
                    pins = listOf(pin(id = "i", direction = UmlPinDirection.IN), pin(id = "o", direction = UmlPinDirection.OUT)),
                ),
        ) shouldBe "action A; input pins: i; output pins: o"
        KuiverActivityNodes.description(
            node = node(kind = UmlActivityNodeKind.ACTION, name = "A", pins = listOf(pin(id = "i", direction = UmlPinDirection.IN))),
        ) shouldBe "action A; input pins: i"
    }

    @Test
    fun `descriptions cap the pins and shorten long labels`() {
        val many = List(33) { pin(id = "p$it", direction = UmlPinDirection.IN) }
        val text = KuiverActivityNodes.description(node = node(kind = UmlActivityNodeKind.ACTION, name = "A", pins = many))
        text.split(", ").size shouldBe UmlPin.MAX_PER_ACTION
        val longPin = pin(id = "l", direction = UmlPinDirection.OUT, name = "x".repeat(10_000))
        val long = KuiverActivityNodes.description(node = node(kind = UmlActivityNodeKind.ACTION, name = "A", pins = listOf(longPin)))
        (long.length < 100) shouldBe true
        long.endsWith("…") shouldBe true
    }

    @Test
    fun `edge style distinguishes control and object flow and shows the guard`() {
        val control = KuiverActivityNodes.edgeStyle(edge = UmlActivityEdge(id = "e", sourceId = "a", targetId = "b"))
        control.dashed shouldBe false
        control.labelText shouldBe null
        val object1 =
            KuiverActivityNodes.edgeStyle(
                UmlActivityEdge(id = "e", sourceId = "a", targetId = "b", isObjectFlow = true, guard = "ok"),
            )
        object1.dashed shouldBe true
        object1.labelText shouldBe "[ok]"
        KuiverActivityNodes.edgeStyle(edge = UmlActivityEdge(id = "e", sourceId = "a", targetId = "b", guard = "  ")).labelText shouldBe
            null
        val hostile =
            KuiverActivityNodes.edgeStyle(
                edge = UmlActivityEdge(id = "e", sourceId = "a", targetId = "b", guard = "g".repeat(10_000)),
            )
        hostile.labelText!!.length shouldBe KuiverActivityNodes.MAX_GUARD_CHARS
    }

    @Test
    fun `the weight is part of the label and only the guard is shortened`() {
        fun label(
            guard: String?,
            weight: String?,
        ) = KuiverActivityNodes
            .edgeStyle(
                UmlActivityEdge(id = "e", sourceId = "a", targetId = "b", guard = guard, weight = weight),
            ).labelText
        label(guard = null, weight = "3") shouldBe "{weight = 3}"
        label(guard = null, weight = "*") shouldBe "{weight = *}"
        label(guard = "ok", weight = "2") shouldBe "[ok] {weight = 2}"
        label(guard = " ", weight = "1") shouldBe "{weight = 1}"
        val long = label(guard = "g".repeat(10_000), weight = "1000000")!!
        long.endsWith(" {weight = 1000000}") shouldBe true
        long.length shouldBe KuiverActivityNodes.MAX_GUARD_CHARS + " {weight = 1000000}".length
    }

    @Test
    fun `the drawing fits the sizes the layout reserves`() {
        val pseudo = UmlLayoutBridge.ACTIVITY_PSEUDO_SIZE
        (2f * KuiverActivityNodes.FINAL_RING_R <= pseudo) shouldBe true
        (2f * KuiverActivityNodes.INITIAL_R <= pseudo) shouldBe true
        (2f * KuiverActivityNodes.FLOW_FINAL_R <= pseudo) shouldBe true
        (KuiverActivityNodes.FLOW_FINAL_X <= KuiverActivityNodes.FLOW_FINAL_R) shouldBe true
        (KuiverActivityNodes.BAR_THICKNESS <= UmlLayoutBridge.ACTIVITY_BAR_HEIGHT) shouldBe true
    }

    @Test
    fun `UML-0089 pins of a call behavior action avoid the bottom strip and equal the shared geometry`() {
        val reserve = UmlCallBehaviorGeometry.PIN_BAND_BOTTOM_RESERVE
        for (n in listOf(1, 3, 32)) {
            for (dir in UmlPinDirection.entries) {
                val pins = List(n) { pin(id = "p$it", direction = dir) }
                val placed = KuiverActivityNodes.pinCentres(pins = pins, w = 200f, h = 700f, bottomReserve = reserve)
                placed.map { it.centre.x to it.centre.y } shouldBe
                    UmlCallBehaviorGeometry.pinCentres(count = n, isInput = dir == UmlPinDirection.IN, w = 200f, h = 700f)
            }
        }
        // default stays as before
        KuiverActivityNodes
            .pinCentres(pins = listOf(pin(id = "a", direction = UmlPinDirection.IN)), w = 160f, h = 90f)
            .single()
            .centre.y shouldBe 45f
        // hostile sizes
        for (h in listOf(Float.NaN, 0f, Float.POSITIVE_INFINITY, 15f)) {
            KuiverActivityNodes
                .pinCentres(pins = listOf(pin(id = "a", direction = UmlPinDirection.IN)), w = 160f, h = h, bottomReserve = reserve) shouldBe
                emptyList()
        }
    }

    @Test
    fun `UML-0089 the description of a call behavior action lists its pins`() {
        val n =
            UmlActivityNode(
                id = "c",
                name = "Check",
                kind = UmlActivityNodeKind.CALL_BEHAVIOR,
                calledActivityId = "chk",
                pins = listOf(pin(id = "c.a", direction = UmlPinDirection.IN, name = "a")),
            )
        val text = KuiverActivityNodes.description(node = n, activitiesById = emptyMap())
        (text.contains("input pins")) shouldBe true
        (text.contains("chk")) shouldBe true
    }
}
