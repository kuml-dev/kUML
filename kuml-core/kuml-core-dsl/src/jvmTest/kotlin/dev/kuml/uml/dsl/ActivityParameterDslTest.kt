package dev.kuml.uml.dsl

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.ParameterEffectKind
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameterNodeRole
import dev.kuml.uml.constraint.ActivityParameterChecks
import dev.kuml.uml.constraint.ActivityPinChecks
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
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

        test("the 65th activity throws") {
            shouldThrow<IllegalStateException> {
                activityDiagram(name = "D") { repeat(UmlActivity.MAX_PER_DIAGRAM + 1) { activity(name = "A$it") } }
            }.message!! shouldContain "64"
            activityDiagram(name = "D") { repeat(UmlActivity.MAX_PER_DIAGRAM) { activity(name = "A$it") } }
                .elements
                .filterIsInstance<UmlActivity>()
                .size shouldBe UmlActivity.MAX_PER_DIAGRAM
        }

        test("two activities side by side, nested in preorder, owners set") {
            val d =
                activityDiagram(name = "D") {
                    activity(name = "A") {
                        parameter(name = "p", type = "T")
                        action(name = "a1")
                        activity(name = "Inner") { action(name = "i1") }
                        activity(name = "Inner2")
                    }
                    activity(name = "B") { action(name = "b1") }
                }
            val acts = d.elements.filterIsInstance<UmlActivity>()
            acts.map { it.name } shouldBe listOf("A", "Inner", "Inner2", "B")
            d.elements.take(4) shouldBe acts
            acts.map { it.ownerActivityId } shouldBe listOf(null, acts[0].id, acts[0].id, null)
            val nodes = d.elements.filterIsInstance<UmlActivityNode>().associateBy { it.name }
            nodes["a1"]!!.ownerActivityId shouldBe acts[0].id
            nodes["i1"]!!.ownerActivityId shouldBe acts[1].id
            nodes["b1"]!!.ownerActivityId shouldBe acts[3].id
            nodes["p"]!!.ownerActivityId shouldBe null
            ActivityParameterChecks.check(d.elements).shouldBeEmpty()
        }

        test("a node keeps the same ID inside a block and flat; a flat script is unchanged") {
            val flat = activityDiagram(name = "D") { action(name = "x") }
            val inBlock = activityDiagram(name = "D") { activity(name = "A") { action(name = "x") } }
            inBlock.elements
                .filterIsInstance<UmlActivityNode>()
                .single()
                .id shouldBe
                flat.elements
                    .filterIsInstance<UmlActivityNode>()
                    .single()
                    .id
            val one = activityDiagram(name = "D") { activity(name = "A") { parameter(name = "p", type = "T") } }
            one.elements.first() shouldBe one.elements.filterIsInstance<UmlActivity>().single()
            one.elements
                .filterIsInstance<UmlActivity>()
                .single()
                .ownerActivityId shouldBe null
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

        test("UML-0078: INOUT creates an input and an output node, the input node is returned") {
            lateinit var returned: UmlActivityNode
            val d =
                activityDiagram(name = "Inout") {
                    activity(name = "Process") {
                        returned = parameter(name = "doc", type = "Doc", direction = ParameterDirection.INOUT)!!
                    }
                }
            val nodes = d.elements.filterIsInstance<UmlActivityNode>()
            nodes.map { it.name } shouldBe listOf("doc", "doc")
            nodes.map { it.parameterRole } shouldBe listOf(UmlParameterNodeRole.INPUT, UmlParameterNodeRole.OUTPUT)
            nodes[0].parameterId shouldBe nodes[1].parameterId
            nodes[0].id shouldBe returned.id
            nodes[0].id shouldNotBe nodes[1].id
            nodes[1].id.endsWith("~2") shouldBe true
            ActivityParameterChecks.check(d.elements).shouldBeEmpty()
        }

        test("UML-0078: inoutParameter can be destructured") {
            val d =
                activityDiagram(name = "Inout") {
                    activity(name = "Process") {
                        val (kIn, kOut) = inoutParameter(name = "doc", type = "Doc", multiplicity = "1..*")
                        kIn.parameterRole shouldBe UmlParameterNodeRole.INPUT
                        kOut.parameterRole shouldBe UmlParameterNodeRole.OUTPUT
                    }
                }
            d.elements
                .filterIsInstance<UmlActivity>()
                .single()
                .parameters
                .single()
                .direction shouldBe ParameterDirection.INOUT
            d.elements.filterIsInstance<UmlActivityNode>() shouldHaveSize 2
        }

        test("UML-0078: InoutNodes.COMBINED creates the legacy single node without a role") {
            val d =
                activityDiagram(name = "Inout") {
                    activity(name = "Process") {
                        parameter(name = "doc", type = "Doc", direction = ParameterDirection.INOUT, inoutNodes = InoutNodes.COMBINED)
                    }
                }
            val node = d.elements.filterIsInstance<UmlActivityNode>().single()
            node.parameterRole shouldBe null
            // UML-0084: the legacy form is valid but deprecated, so exactly the warning KUML-UML-W025 remains
            ActivityParameterChecks.check(d.elements).map { it.code to it.isError } shouldBe
                listOf(ActivityParameterChecks.PARAMETER_INOUT_COMBINED_NODE to false)
        }

        test("UML-0078: COMBINED for a direction other than INOUT throws; node = false creates nothing; IN and OUT stay single nodes") {
            shouldThrow<IllegalArgumentException> {
                activityDiagram(name = "Bad") {
                    activity(name = "Process") { parameter(name = "x", type = "T", inoutNodes = InoutNodes.COMBINED) }
                }
            }
            val none =
                activityDiagram(name = "None") {
                    activity(name = "Process") {
                        parameter(name = "x", type = "T", direction = ParameterDirection.INOUT, node = false) shouldBe null
                    }
                }
            none.elements.filterIsInstance<UmlActivityNode>().shouldBeEmpty()
            val plain =
                activityDiagram(name = "Plain") {
                    activity(name = "Process") {
                        parameter(name = "a", type = "T")
                        parameter(name = "b", type = "T", direction = ParameterDirection.OUT)
                    }
                }
            plain.elements.filterIsInstance<UmlActivityNode>().map { it.parameterRole } shouldBe listOf(null, null)
        }
    })
