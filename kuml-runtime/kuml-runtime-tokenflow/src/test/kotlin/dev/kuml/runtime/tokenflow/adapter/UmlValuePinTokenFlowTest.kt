package dev.kuml.runtime.tokenflow.adapter

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.runtime.TraceEntry
import dev.kuml.runtime.tokenflow.TokenFlowEngine
import dev.kuml.runtime.tokenflow.TokenFlowOutcome
import dev.kuml.uml.UmlActivityNode
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Wave D8: an action owned by an action input pin is never a token flow node; the owner still runs. */
class UmlValuePinTokenFlowTest :
    FunSpec({
        test("owned actions are not nodes, are never invoked, and the flow terminates") {
            lateinit var owner: UmlActivityNode
            val d =
                activityDiagram(name = "Flow") {
                    lateinit var start: UmlActivityNode
                    lateinit var end: UmlActivityNode
                    activity(name = "Flow") {
                        val v = variable(name = "x", type = "T")
                        start = initial()
                        owner =
                            action(name = "Use") {
                                valuePin(name = "k", value = "1")
                                actionInputPin(name = "in", type = "T") { readVariable(variable = v) }
                            }
                        end = activityFinal()
                    }
                    edge(from = start, to = owner)
                    edge(from = owner, to = end)
                }
            val ownedId =
                d.elements
                    .filterIsInstance<UmlActivityNode>()
                    .single { it.id != owner.id && it.kind.name == "READ_VARIABLE" }
                    .id
            val spec = UmlActivityTokenFlowAdapter.toSpec(d)
            (ownedId in spec.nodes) shouldBe false
            TokenFlowEngine.sandboxed(spec = spec).use {
                val result = it.engine.run(initial = it.engine.start().instance)
                result.outcome shouldBe TokenFlowOutcome.Terminated
                val invoked = result.trace.filterIsInstance<TraceEntry.ActivityActionInvoked>().map { e -> e.nodeId }
                (owner.id in invoked) shouldBe true
                (ownedId in invoked) shouldBe false
            }
        }

        test("a hostile cycle of owned actions does not hang the adapter") {
            val a =
                UmlActivityNode(
                    id = "a",
                    name = "a",
                    kind = dev.kuml.uml.UmlActivityNodeKind.ACTION,
                    pins =
                        listOf(
                            dev.kuml.uml.UmlPin(id = "a.i", name = "i", direction = dev.kuml.uml.UmlPinDirection.IN, fromActionId = "b"),
                        ),
                )
            val b =
                UmlActivityNode(
                    id = "b",
                    name = "b",
                    kind = dev.kuml.uml.UmlActivityNodeKind.ACTION,
                    pins =
                        listOf(
                            dev.kuml.uml.UmlPin(id = "b.i", name = "i", direction = dev.kuml.uml.UmlPinDirection.IN, fromActionId = "a"),
                        ),
                )
            val d =
                dev.kuml.core.model.KumlDiagram(
                    id = "d",
                    name = "d",
                    type = dev.kuml.core.model.DiagramType.ACTIVITY,
                    elements = listOf(a, b),
                )
            UmlActivityTokenFlowAdapter.toSpec(d).nodes.size shouldBe 0
        }
    })
