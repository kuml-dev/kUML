package dev.kuml.runtime.tokenflow.adapter

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.runtime.TraceEntry
import dev.kuml.runtime.tokenflow.TokenFlowEngine
import dev.kuml.runtime.tokenflow.TokenFlowOutcome
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlExpansionKind
import dev.kuml.uml.UmlInterruptibleRegion
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe

/** UML 2.5.1 16.12: an expansion region is simulated flat, its children run exactly once. */
class UmlActivityExpansionTokenFlowTest :
    FunSpec({
        fun diagram(mode: UmlExpansionKind): KumlDiagram =
            activityDiagram(name = "Check") {
                lateinit var start: UmlActivityNode
                lateinit var region: UmlActivityNode
                lateinit var one: UmlActivityNode
                lateinit var two: UmlActivityNode
                lateinit var end: UmlActivityNode
                activity(name = "Check") {
                    start = initial()
                    region =
                        expansion(name = "Lines", mode = mode, inputs = listOf("lines"), outputs = listOf("checked")) {
                            one = action("Check line")
                            two = action("Price line")
                        }
                    end = activityFinal()
                }
                edge(from = start, to = region, toPin = "lines")
                edge(from = region, to = one, fromPin = "lines")
                edge(from = one, to = two)
                edge(from = two, to = region, toPin = "checked")
                edge(from = region, to = end, fromPin = "checked")
            }

        fun fired(d: KumlDiagram): List<String> {
            val spec = UmlActivityTokenFlowAdapter.toSpec(d)
            return TokenFlowEngine.sandboxed(spec = spec).use {
                val result = it.engine.run(initial = it.engine.start().instance)
                result.outcome shouldBe TokenFlowOutcome.Terminated
                result.trace.filterIsInstance<TraceEntry.ActivityActionInvoked>().map { entry -> entry.nodeId }
            }
        }

        test("terminates, runs every child once and behaves the same in all three modes") {
            val runs = UmlExpansionKind.entries.map { fired(diagram(it)) }
            runs.distinct().size shouldBe 1
            val children =
                diagram(UmlExpansionKind.PARALLEL)
                    .elements
                    .filterIsInstance<UmlActivityNode>()
                    .filter { it.name == "Check line" || it.name == "Price line" }
            children.size shouldBe 2
            for (child in children) runs.first().count { it == child.id } shouldBe 1
        }

        test("one warning per region with the documented text") {
            val spec = UmlActivityTokenFlowAdapter.toSpec(diagram(UmlExpansionKind.STREAM))
            val issue = spec.validate().single { it.code == "EXPANSION_REGION_NOT_SIMULATED" }
            issue.message shouldBe
                "Expansion region 'Lines' (stream) is simulated as a plain structured node: its children run once, flat; " +
                "each expansion node passes exactly one token through, no per-element iteration."
        }

        test("expansion nodes are members of the interruptible region of their expansion region") {
            lateinit var region: UmlActivityNode
            lateinit var guarded: UmlInterruptibleRegion
            val d =
                activityDiagram(name = "G") {
                    activity(name = "G") {
                        guarded =
                            region(name = "Guarded") {
                                region = expansion(name = "X", inputs = listOf("in")) { action("a") }
                            }
                    }
                }
            val members =
                UmlActivityTokenFlowAdapter
                    .toSpec(d)
                    .regions
                    .single()
                    .memberNodeIds
            members.toList() shouldContainAll listOf(region.id, region.expansionNodes.single().id)
            guarded.name shouldBe "Guarded"
        }
    })
