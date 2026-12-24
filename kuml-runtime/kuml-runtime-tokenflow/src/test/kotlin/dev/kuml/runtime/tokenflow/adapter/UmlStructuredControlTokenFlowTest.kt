package dev.kuml.runtime.tokenflow.adapter

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.runtime.TraceEntry
import dev.kuml.runtime.tokenflow.TokenFlowEngine
import dev.kuml.runtime.tokenflow.TokenFlowOutcome
import dev.kuml.runtime.tokenflow.TokenFlowSeverity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.isStructuredControlKind
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain as shouldContainText

/**
 * Wave D7: a conditional, loop or sequence node is simulated as one action; the adapter says so with one warning per node
 * (`STRUCTURED_CONTROL_NOT_SIMULATED`) instead of pretending to run the sections.
 */
class UmlStructuredControlTokenFlowTest :
    FunSpec({
        fun diagram(kind: String): KumlDiagram =
            activityDiagram(name = "Flow") {
                lateinit var start: UmlActivityNode
                lateinit var control: UmlActivityNode
                lateinit var end: UmlActivityNode
                activity(name = "Flow") {
                    start = initial()
                    control =
                        when (kind) {
                            "sequence" -> sequence(name = "Steps") { action("One") }
                            "loop" ->
                                loop(name = "Again") {
                                    var t: UmlActivityNode? = null
                                    test { t = action(name = "More?") { outputPin(name = "ok", type = "Boolean") } }
                                    body { action("Step") }
                                    decider(t!!.pins.single())
                                }
                            else ->
                                conditional(name = "Pick") {
                                    clause {
                                        var t: UmlActivityNode? = null
                                        test { t = action(name = "Yes?") { outputPin(name = "ok", type = "Boolean") } }
                                        body { action("Do") }
                                        decider(t!!.pins.single())
                                    }
                                }
                        }
                    end = activityFinal()
                }
                edge(from = start, to = control)
                edge(from = control, to = end)
            }

        for (kind in listOf("sequence", "loop", "conditional")) {
            test("a $kind node is one action with one warning, and the flow terminates") {
                val d = diagram(kind)
                val spec = UmlActivityTokenFlowAdapter.toSpec(d)
                val issue = spec.validate().single { it.code == "STRUCTURED_CONTROL_NOT_SIMULATED" }
                issue.severity shouldBe TokenFlowSeverity.WARNING
                issue.message shouldContainText "simulated as one action"
                TokenFlowEngine.sandboxed(spec = spec).use {
                    val result = it.engine.run(initial = it.engine.start().instance)
                    result.outcome shouldBe TokenFlowOutcome.Terminated
                    val controlId =
                        d.elements
                            .filterIsInstance<UmlActivityNode>()
                            .single { n -> n.kind.isStructuredControlKind && n.parentNodeId == null }
                            .id
                    result.trace.filterIsInstance<TraceEntry.ActivityActionInvoked>().map { e -> e.nodeId } shouldContain controlId
                }
            }
        }

        test("a diagram without control nodes gets no such warning") {
            val d =
                activityDiagram(name = "Plain") {
                    lateinit var a: UmlActivityNode
                    lateinit var s: UmlActivityNode
                    lateinit var e: UmlActivityNode
                    activity(name = "Plain") {
                        s = initial()
                        a = action("Work")
                        e = activityFinal()
                    }
                    edge(from = s, to = a)
                    edge(from = a, to = e)
                }
            UmlActivityTokenFlowAdapter.toSpec(d).validate().none { it.code == "STRUCTURED_CONTROL_NOT_SIMULATED" } shouldBe true
        }
    })
