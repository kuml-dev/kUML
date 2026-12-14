package dev.kuml.runtime.tokenflow.adapter

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.runtime.TraceEntry
import dev.kuml.runtime.tokenflow.TokenFlowEngine
import dev.kuml.runtime.tokenflow.TokenFlowOutcome
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlInterruptibleRegion
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

/** UML-0090: regions of an activity diagram become token-flow regions. */
class UmlActivityRegionTokenFlowTest :
    FunSpec({
        fun node(
            id: String,
            regionIds: List<String> = emptyList(),
            parentNodeId: String? = null,
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = UmlActivityNodeKind.ACTION,
            regionIds = regionIds,
            parentNodeId = parentNodeId,
        )

        fun specOf(
            regions: List<UmlInterruptibleRegion>,
            nodes: List<UmlActivityNode>,
        ) = UmlActivityTokenFlowAdapter.toSpec(
            KumlDiagram(
                name = "d",
                type = DiagramType.ACTIVITY,
                elements = listOf(UmlActivity(id = "act", name = "A", regions = regions)) + nodes,
            ),
        )

        test("a DSL diagram with a region and a structured node interrupts end to end") {
            lateinit var split: UmlActivityNode
            lateinit var charge: UmlActivityNode
            lateinit var timeout: UmlActivityNode
            lateinit var structured: UmlActivityNode
            val diagram =
                activityDiagram(name = "Pay") {
                    lateinit var start: UmlActivityNode
                    lateinit var cancelled: UmlActivityNode
                    lateinit var guarded: UmlInterruptibleRegion
                    activity(name = "Pay") {
                        start = initial()
                        guarded =
                            region(name = "Guarded") {
                                split = fork()
                                structured = structured(name = "Charge card") { charge = action("Capture") }
                                timeout = action("Timeout")
                            }
                        cancelled = action("Cancel order")
                    }
                    edge(from = start, to = split)
                    edge(from = split, to = charge)
                    edge(from = split, to = timeout)
                    interrupts(region = guarded, edge = edge(from = timeout, to = cancelled))
                }
            val spec = UmlActivityTokenFlowAdapter.toSpec(diagram)
            spec.regions.single().memberNodeIds shouldBe setOf(split.id, structured.id, charge.id, timeout.id)

            TokenFlowEngine.sandboxed(spec = spec).use {
                val start = it.engine.start()
                val result = it.engine.run(initial = start.instance)
                result.outcome shouldBe TokenFlowOutcome.Terminated
                result.trace.filterIsInstance<TraceEntry.RegionInterrupted>().size shouldBe 1
            }
        }

        test("children of a structured node are members without own regionIds") {
            val regions = listOf(UmlInterruptibleRegion(id = "R", name = "R"))
            val spec =
                specOf(
                    regions,
                    listOf(node("s", regionIds = listOf("R")), node("c", parentNodeId = "s"), node("g", parentNodeId = "c"), node("o")),
                )
            spec.regions.single().memberNodeIds shouldBe setOf("s", "c", "g")
        }

        test("a parent cycle and a too deep chain are bounded") {
            val regions = listOf(UmlInterruptibleRegion(id = "R", name = "R"))
            val cycle = specOf(regions, listOf(node("a", parentNodeId = "b"), node("b", parentNodeId = "a")))
            cycle.regions.single().memberNodeIds shouldBe emptySet()

            val chain =
                listOf(node("n0", regionIds = listOf("R"))) +
                    (1..UmlActivityNode.MAX_STRUCTURE_DEPTH + 3).map { node("n$it", parentNodeId = "n${it - 1}") }
            val members = specOf(regions, chain).regions.single().memberNodeIds
            members shouldBe (0..UmlActivityNode.MAX_STRUCTURE_DEPTH).map { "n$it" }.toSet()
        }

        test("region and interrupting edge caps apply") {
            val edgeIds = (1..UmlInterruptibleRegion.MAX_INTERRUPTING_EDGES + 1).map { "e$it" }
            val regions =
                (1..UmlActivity.MAX_REGIONS + 1).map {
                    UmlInterruptibleRegion(id = "r$it", name = "r$it", interruptingEdgeIds = edgeIds)
                }
            val spec = specOf(regions, listOf(node("a")))
            spec.regions.size shouldBe UmlActivity.MAX_REGIONS
            spec.regions
                .first()
                .interruptingEdgeIds.size shouldBe UmlInterruptibleRegion.MAX_INTERRUPTING_EDGES
        }

        test("a diagram without regions has none") {
            specOf(emptyList(), listOf(node("a"))).regions.shouldBeEmpty()
        }
    })
