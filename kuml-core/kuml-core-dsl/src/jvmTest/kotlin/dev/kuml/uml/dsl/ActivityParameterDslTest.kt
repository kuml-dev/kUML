package dev.kuml.uml.dsl

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.ParameterEffectKind
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.constraint.ActivityParameterChecks
import dev.kuml.uml.constraint.ActivityPinChecks
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** UML-0076: `activity { parameter(...) }` in the activity diagram builder (figure 9.9 of the UML specification). */
class ActivityParameterDslTest :
    FunSpec({
        test("figure 9.9: parameter nodes, pins and object flows; no findings") {
            val d =
                activityDiagram(name = "Figure 9.9") {
                    lateinit var pIn: UmlActivityNode
                    lateinit var pStream: UmlActivityNode
                    lateinit var pOut: UmlActivityNode
                    activity(name = "Process Order") {
                        pIn = parameter(name = "order", type = "Order")!!
                        pStream = parameter(name = "coupons", type = "Coupon", isStream = true, multiplicity = "0..*")!!
                        pOut = parameter(name = "receipt", type = "Receipt", direction = ParameterDirection.OUT)!!
                    }
                    val pay =
                        action(name = "Pay") {
                            inputPin(name = "order", type = "Order")
                            inputPin(name = "coupons", type = "Coupon", isStream = true)
                            outputPin(name = "receipt", type = "Receipt")
                        }
                    edge(from = pIn, to = pay, toPin = "order")
                    edge(from = pStream, to = pay, toPin = "coupons")
                    edge(from = pay, to = pOut, fromPin = "receipt")
                }
            val activity = d.elements.filterIsInstance<UmlActivity>().single()
            d.elements.first() shouldBe activity
            activity.parameters.map { it.name } shouldBe listOf("order", "coupons", "receipt")
            activity.parameters.map { it.id } shouldBe listOf("${activity.id}.order", "${activity.id}.coupons", "${activity.id}.receipt")
            activity.parameters[1].isStream shouldBe true
            activity.parameters[1].multiplicity shouldBe Multiplicity(lower = 0, upper = null)
            activity.parameters[2].direction shouldBe ParameterDirection.OUT
            activity.parameters[0].type.name shouldBe "Order"
            val nodes = d.elements.filterIsInstance<UmlActivityNode>().filter { it.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER }
            nodes.map { it.parameterId } shouldBe activity.parameters.map { it.id }
            val edges = d.elements.filterIsInstance<UmlActivityEdge>()
            edges.all { it.isObjectFlow } shouldBe true
            edges.map { it.sourcePinId } shouldBe listOf(null, null, "${edges[2].sourceId}.receipt")
            ActivityParameterChecks.check(d.elements).shouldBeEmpty()
            ActivityPinChecks.check(d.elements).shouldBeEmpty()
        }

        test("a second activity throws with the name of the first") {
            val e =
                shouldThrow<IllegalStateException> {
                    activityDiagram(name = "D") {
                        activity(name = "First")
                        activity(name = "Second")
                    }
                }
            e.message shouldBe "activity already defined: First"
            val longName = "N".repeat(200)
            shouldThrow<IllegalStateException> {
                activityDiagram(name = "D") {
                    activity(name = longName)
                    activity(name = "x")
                }
            }.message!!.length shouldBe "activity already defined: ".length + 80
        }

        test("node = false returns null, creates no node and keeps the parameter") {
            val d =
                activityDiagram(name = "D") {
                    activity(name = "A") {
                        parameter(name = "hidden", type = "T", node = false) shouldBe null
                        parameter(
                            name = "effect",
                            type = "T",
                            effect = ParameterEffectKind.READ,
                            isException = true,
                            direction = ParameterDirection.OUT,
                        )
                    }
                }
            d.elements.filterIsInstance<UmlActivityNode>().size shouldBe 1
            val activity = d.elements.filterIsInstance<UmlActivity>().single()
            activity.parameters.size shouldBe 2
            activity.parameters[1].effect shouldBe ParameterEffectKind.READ
            activity.parameters[1].isException shouldBe true
        }

        test("an invalid multiplicity throws IllegalArgumentException") {
            shouldThrow<IllegalArgumentException> {
                activityDiagram(name = "D") { activity(name = "A") { parameter(name = "p", type = "T", multiplicity = "x..y..z") } }
            }
        }

        test("a parameter node named like an action gets its own ID") {
            val d =
                activityDiagram(name = "D") {
                    activity(name = "A") { parameter(name = "Pay", type = "T") }
                    action(name = "Pay")
                }
            val ids = d.elements.filterIsInstance<UmlActivityNode>().map { it.id }
            ids.toSet().size shouldBe 2
        }

        test("a repeated parameter name gets a distinct parameter ID") {
            val d =
                activityDiagram(name = "D") {
                    activity(name = "A") {
                        parameter(name = "p", type = "T")
                        parameter(name = "p", type = "T")
                    }
                }
            val ids =
                d.elements
                    .filterIsInstance<UmlActivity>()
                    .single()
                    .parameters
                    .map { it.id }
            ids.toSet().size shouldBe 2
        }

        test("a pin name given at a parameter node is kept and reported (E037)") {
            val d =
                activityDiagram(name = "D") {
                    lateinit var node: UmlActivityNode
                    activity(name = "A") { node = parameter(name = "p", type = "T")!! }
                    val a = action(name = "X")
                    edge(from = node, to = a, fromPin = "nope")
                }
            ActivityPinChecks.check(d.elements).map { it.code } shouldBe listOf(ActivityPinChecks.PIN_EDGE_UNKNOWN)
            val edge = d.elements.filterIsInstance<UmlActivityEdge>().single()
            edge.isObjectFlow shouldBe true
            edge.sourcePinId!! shouldContain ".nope"
        }
    })
