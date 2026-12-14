package dev.kuml.runtime.tokenflow.adapter

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.runtime.tokenflow.TestFixtures.engineOf
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe

/** UML-0090: the partition properties have no effect on the token flow. */
class UmlActivityPartitionPropertiesTokenFlowTest :
    FunSpec({
        fun run(partition: UmlActivityPartition) =
            UmlActivityTokenFlowAdapter
                .toSpec(
                    KumlDiagram(
                        name = "d",
                        type = DiagramType.ACTIVITY,
                        elements =
                            listOf(
                                UmlActivity(id = "A", name = "A", partitions = listOf(partition)),
                                UmlActivityNode(id = "i", name = "i", kind = UmlActivityNodeKind.INITIAL),
                                UmlActivityNode(id = "a", name = "a", kind = UmlActivityNodeKind.ACTION, partitionIds = listOf("p")),
                                UmlActivityNode(id = "f", name = "f", kind = UmlActivityNodeKind.ACTIVITY_FINAL),
                                UmlActivityEdge(id = "e1", sourceId = "i", targetId = "a"),
                                UmlActivityEdge(id = "e2", sourceId = "a", targetId = "f"),
                            ),
                    ),
                ).let { spec ->
                    engineOf(spec = spec).use { sandbox ->
                        val start = sandbox.engine.start()
                        val rest = sandbox.engine.run(initial = start.instance)
                        (start.trace + rest.trace).map { it.toString().replace(Regex("timestamp[^,)]*"), "") } to rest.outcome
                    }
                }

        test("same token run with and without isDimension, isExternal, represents and edge") {
            val plain = run(UmlActivityPartition(id = "p", name = "P"))
            val flagged =
                run(
                    UmlActivityPartition(
                        id = "p",
                        name = "P",
                        isDimension = true,
                        isExternal = true,
                        representsId = "a",
                        edgeIds = listOf("e2"),
                    ),
                )
            plain.first.shouldNotBeEmpty()
            flagged shouldBe plain
        }
    })
