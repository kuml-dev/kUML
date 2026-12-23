package dev.kuml.uml.dsl

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.constraint.ActivityParameterChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

/** Wave D3: the six simple-action builders on the diagram builder and in an activity scope. */
class ActivitySimpleActionDslTest :
    FunSpec({
        test("the diagram builder creates the six actions with pins, payloads and flags") {
            val d =
                activityDiagram(name = "Simple") {
                    createObject(classifier = "Order")
                    destroyObject(targetType = "Order", destroyLinks = true, destroyOwnedObjects = true)
                    readSelf(type = "Cart")
                    valueSpecification(value = "42", type = "Int")
                    raiseException(exceptionType = "Failure")
                    broadcastSignal(signal = "Shutdown") {
                        argument(name = "reason", type = "String")
                        argument(name = "code", multiplicity = "0..1")
                    }
                }
            val nodes = d.elements.filterIsInstance<UmlActivityNode>()
            nodes.map { it.kind } shouldBe UmlActivityNodeKind.entries.dropLast(12).takeLast(6)
            nodes.map { it.id }.toSet().size shouldBe 6
            val create = nodes[0]
            create.classifierName shouldBe "Order"
            create.pins.map { it.id } shouldBe listOf("${create.id}.result")
            create.pins.single().direction shouldBe UmlPinDirection.OUT
            create.pins.single().type shouldBe "Order"
            val destroy = nodes[1]
            destroy.isDestroyLinks shouldBe true
            destroy.isDestroyOwnedObjects shouldBe true
            destroy.pins.single().id shouldBe "${destroy.id}.target"
            nodes[2].pins.single().type shouldBe "Cart"
            nodes[3].valueText shouldBe "42"
            nodes[4].pins.single().let { it.name to it.direction } shouldBe ("exception" to UmlPinDirection.IN)
            val broadcast = nodes[5]
            broadcast.signalName shouldBe "Shutdown"
            broadcast.pins.map { it.id } shouldBe listOf("${broadcast.id}.reason", "${broadcast.id}.code")
            broadcast.pins.all { it.direction == UmlPinDirection.IN } shouldBe true
            broadcast.pins[1].multiplicity shouldBe "0..1"
            ActivityParameterChecks.check(d.elements).shouldBeEmpty()
        }

        test("the activity scope creates the same actions as members of the frame") {
            val d =
                activityDiagram(name = "Scoped") {
                    activity(name = "A") {
                        createObject(name = "Make", classifier = "Order")
                        broadcastSignal(signal = "Stop")
                        raiseException()
                    }
                }
            val activity = d.elements.filterIsInstance<UmlActivity>().single()
            val nodes = d.elements.filterIsInstance<UmlActivityNode>()
            nodes.size shouldBe 3
            nodes.all { it.ownerActivityId == activity.id } shouldBe true
            nodes[0].name shouldBe "Make"
            nodes[0].pins.single().id shouldBe "${nodes[0].id}.result"
            ActivityParameterChecks.check(d.elements).shouldBeEmpty()
        }
    })
