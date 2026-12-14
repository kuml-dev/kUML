package dev.kuml.layout.bridge

import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.layout.LayoutDirection
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.shouldBe

/** UML conformance wave 58: boxes grow with the direction in a signature and with the partition line. */
class UmlWave58SizeTest :
    FunSpec({
        fun sizeOf(
            id: String,
            vararg elements: KumlElement,
        ) = UmlContentSizeProvider(
            diagram = KumlDiagram(name = "D", elements = elements.toList()),
            layoutDirection = LayoutDirection.TopToBottom,
        ).sizeOf(elementId = id, elementKind = "any")

        fun cls(direction: ParameterDirection) =
            UmlClass(
                id = "c",
                name = "C",
                operations =
                    listOf(
                        UmlOperation(
                            id = "o",
                            name = "computeSomethingWithARatherLongName",
                            parameters =
                                listOf(
                                    UmlParameter(id = "p", name = "value", type = UmlTypeRef(name = "Money"), direction = direction),
                                ),
                        ),
                    ),
            )

        test("out and inout widen a class box") {
            val plain = sizeOf("c", cls(ParameterDirection.IN)).width
            plain shouldBeGreaterThan UmlContentSizeProvider.DEFAULT_W
            val out = sizeOf("c", cls(ParameterDirection.OUT)).width
            out shouldBeGreaterThan plain
            sizeOf("c", cls(ParameterDirection.INOUT)).width shouldBeGreaterThan out
        }

        val activity =
            UmlActivity(
                id = "A",
                name = "A",
                partitions =
                    listOf("Shop", "Warehouse operations", "Accounting department").mapIndexed { i, n ->
                        UmlActivityPartition(id = "A.$i", name = n)
                    },
            )
        val pin = UmlPin(id = "n.in", name = "order", direction = UmlPinDirection.IN)

        fun node(
            kind: UmlActivityNodeKind,
            partitions: Int,
            pins: List<UmlPin> = emptyList(),
        ) = UmlActivityNode(id = "n", name = "Act", kind = kind, pins = pins, partitionIds = List(partitions) { "A.$it" })

        val cases =
            listOf(
                UmlActivityNodeKind.ACTION to emptyList(),
                UmlActivityNodeKind.ACTION to listOf(pin),
                UmlActivityNodeKind.CALL_BEHAVIOR to emptyList(),
                UmlActivityNodeKind.CALL_BEHAVIOR to listOf(pin),
                UmlActivityNodeKind.OBJECT to emptyList(),
            )

        test("the partition line adds 14 to the height, one partition changes nothing") {
            for ((kind, pins) in cases) {
                val plain = sizeOf("n", activity, node(kind, 0, pins))
                sizeOf("n", activity, node(kind, 1, pins)) shouldBe plain
                val two = sizeOf("n", activity, node(kind, 2, pins))
                two.height shouldBe plain.height + 14f
                // A long line also widens the box.
                sizeOf("n", activity, node(kind, 3, pins)).width shouldBeGreaterThan plain.width
            }
        }
    })
