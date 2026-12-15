package dev.kuml.uml.dsl

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlInterruptibleRegion
import dev.kuml.uml.constraint.ActivityParameterChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

/** UML conformance wave 79: `sendSignal`, `acceptEvent` and `acceptTimeEvent` on the diagram builder and in an activity scope. */
class ActivityEventActionDslTest :
    FunSpec({
        test("the diagram builder creates the three event actions with their texts") {
            val d =
                activityDiagram(name = "Events") {
                    sendSignal(name = "Notify", signal = "Order")
                    acceptEvent(signal = "Cancel")
                    acceptTimeEvent(time = "after 5 min")
                }
            val nodes = d.elements.filterIsInstance<UmlActivityNode>()
            nodes.map { it.kind } shouldBe
                listOf(UmlActivityNodeKind.SEND_SIGNAL, UmlActivityNodeKind.ACCEPT_EVENT, UmlActivityNodeKind.ACCEPT_TIME_EVENT)
            nodes.map { it.signalName } shouldBe listOf("Order", "Cancel", null)
            nodes.map { it.timeExpression } shouldBe listOf(null, null, "after 5 min")
            nodes.map { it.name } shouldBe listOf("Notify", "", "")
            nodes.map { it.id }.toSet().size shouldBe 3
            ActivityParameterChecks.check(d.elements).shouldBeEmpty()
        }

        test("blank names get stable, distinct IDs") {
            fun ids() =
                activityDiagram(name = "X") {
                    acceptEvent(signal = "A")
                    acceptEvent(signal = "B")
                    sendSignal(signal = "C")
                    acceptTimeEvent(time = "at 18:00")
                }.elements
                    .filterIsInstance<UmlActivityNode>()
                    .map { it.id }
            val first = ids()
            first.toSet().size shouldBe 4
            ids() shouldBe first
            first.take(2).all { it.contains("accept") } shouldBe true
        }

        test("an accept event action in an interruptible region interrupts it (boundary event pattern)") {
            lateinit var region: UmlInterruptibleRegion
            lateinit var cancel: UmlActivityNode
            val d =
                activityDiagram(name = "Order") {
                    lateinit var handle: UmlActivityNode
                    lateinit var cancelled: UmlActivityNode
                    activity(name = "A") {
                        region =
                            region(name = "R") {
                                handle = action("Handle order")
                                cancel = acceptEvent(signal = "Cancel")
                            }
                        cancelled = action("Cancel order")
                    }
                    val e = edge(from = cancel, to = cancelled)
                    interrupts(region = region, edge = e)
                    edge(from = handle, to = cancelled)
                }
            val activity = d.elements.filterIsInstance<UmlActivity>().single()
            cancel.ownerActivityId shouldBe activity.id
            cancel.regionIds shouldBe listOf(activity.regions.single().id)
            activity.regions
                .single()
                .interruptingEdgeIds.size shouldBe 1
            ActivityParameterChecks.check(d.elements).shouldBeEmpty()
        }

        test("an empty signal is a validation error, not an exception") {
            val d = activityDiagram(name = "E") { sendSignal(signal = "") }
            ActivityParameterChecks.check(d.elements).map { it.code } shouldBe listOf("KUML-UML-E061")
        }
    })
