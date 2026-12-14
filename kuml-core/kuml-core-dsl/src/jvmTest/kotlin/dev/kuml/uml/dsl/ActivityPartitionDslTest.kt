package dev.kuml.uml.dsl

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityPartition
import dev.kuml.uml.constraint.ActivityParameterChecks
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

/** UML-0082: `partition(...)` in an activity scope and `weight` on edges. */
class ActivityPartitionDslTest :
    FunSpec({
        test("partition sets the membership and the partitions of the activity") {
            lateinit var a: UmlActivityNode
            lateinit var b: UmlActivityNode
            lateinit var c: UmlActivityNode
            val d =
                activityDiagram(name = "Lanes") {
                    activity(name = "Order") {
                        partition(name = "Kunde") { a = action("bestellen") }
                        partition(name = "Shop") { b = action("pruefen") }
                        c = action("outside")
                    }
                }
            val act = d.elements.filterIsInstance<UmlActivity>().single()
            act.partitions.map { it.name } shouldBe listOf("Kunde", "Shop")
            act.partitions.map { it.id } shouldBe listOf("Order.Kunde", "Order.Shop")
            a.partitionIds shouldBe listOf("Order.Kunde")
            b.partitionIds shouldBe listOf("Order.Shop")
            c.partitionIds shouldBe emptyList()
        }

        test("two partitions with the same name get distinct IDs") {
            val d =
                activityDiagram(name = "Lanes") {
                    activity(name = "A") {
                        partition(name = "P") { action("x") }
                        partition(name = "P") { action("y") }
                    }
                }
            val ids =
                d.elements
                    .filterIsInstance<UmlActivity>()
                    .single()
                    .partitions
                    .map { it.id }
            ids.size shouldBe 2
            ids.toSet().size shouldBe 2
            ActivityParameterChecks.check(d.elements).shouldBeEmpty()
        }

        test("nested partitions: IDs, order, innermost membership and the outer partition after the block") {
            lateinit var inside: UmlActivityNode
            lateinit var own: UmlActivityNode
            lateinit var after: UmlActivityNode
            lateinit var outside: UmlActivityNode
            val d =
                activityDiagram(name = "X") {
                    activity(name = "Order") {
                        partition(name = "Company") {
                            partition(name = "Sales") {
                                partition(name = "Inside") { inside = action("a") }
                                own = action("b")
                            }
                            partition(name = "Sales") { action("c") }
                            after = action("d")
                        }
                        outside = action("e")
                    }
                }
            val partitions =
                d.elements
                    .filterIsInstance<UmlActivity>()
                    .single()
                    .partitions
            partitions.take(3).map { it.id } shouldBe listOf("Order.Company", "Order.Company.Sales", "Order.Company.Sales.Inside")
            partitions.map { it.name } shouldBe listOf("Company", "Sales", "Inside", "Sales")
            partitions.map { it.id }.toSet().size shouldBe 4
            partitions.map { it.superPartitionId } shouldBe
                listOf(null, "Order.Company", "Order.Company.Sales", "Order.Company")
            inside.partitionIds shouldBe listOf("Order.Company.Sales.Inside")
            own.partitionIds shouldBe listOf("Order.Company.Sales")
            after.partitionIds shouldBe listOf("Order.Company")
            outside.partitionIds shouldBe emptyList()
            ActivityParameterChecks.check(d.elements).filter { it.isError }.shouldBeEmpty()
        }

        test("the partition cap counts all levels") {
            shouldThrow<IllegalStateException> {
                activityDiagram(name = "X") {
                    activity(name = "A") {
                        partition(name = "P") {
                            repeat(UmlActivity.MAX_PARTITIONS) { partition(name = "Q$it") { action("x$it") } }
                        }
                    }
                }
            }
        }

        test("more than MAX_PARTITIONS partitions throw") {
            shouldThrow<IllegalStateException> {
                activityDiagram(name = "X") {
                    activity(name = "A") { repeat(UmlActivity.MAX_PARTITIONS + 1) { partition(name = "P$it") { action("x$it") } } }
                }
            }
        }

        test("a model built with partitions validates without findings") {
            val d =
                activityDiagram(name = "Lanes") {
                    activity(name = "Order") {
                        partition(name = "Kunde") { action("bestellen") }
                        partition(name = "Shop") { action("pruefen") }
                    }
                }
            ActivityParameterChecks.check(d.elements).shouldBeEmpty()
        }

        test("weight and weightAll set the edge weight, the edge ID does not change") {
            lateinit var a: UmlActivityNode
            lateinit var b: UmlActivityNode
            val d =
                activityDiagram(name = "W") {
                    a = action("a")
                    b = action("b")
                    edge(from = a, to = b, weight = 3)
                    edge(from = b, to = a, weightAll = true)
                    edge(from = a, to = a)
                }
            val edges = d.elements.filterIsInstance<UmlActivityEdge>()
            edges.map { it.weight } shouldBe listOf("3", "*", null)
            edges[0].id shouldBe "edge::${a.id}-->${b.id}"
        }

        test("invalid weights are refused early") {
            for (bad in listOf(0, -1, 1_000_001)) {
                shouldThrow<IllegalArgumentException> {
                    activityDiagram(name = "W") {
                        val a = action("a")
                        edge(from = a, to = a, weight = bad)
                    }
                }
            }
            shouldThrow<IllegalArgumentException> {
                activityDiagram(name = "W") {
                    val a = action("a")
                    edge(from = a, to = a, weight = 2, weightAll = true)
                }
            }
        }

        test("partition returns the partition with its properties, inPartition adds an edge once") {
            lateinit var lane: UmlActivityPartition
            lateinit var a: UmlActivityNode
            lateinit var b: UmlActivityNode
            val d =
                activityDiagram(name = "Lanes") {
                    val order = action("order")
                    activity(name = "A") {
                        lane =
                            partition(name = "P", isDimension = true, isExternal = true, represents = order) {
                                a = action("x")
                                b = action("y")
                            }
                    }
                    val e = edge(from = a, to = b)
                    inPartition(partition = lane, edge = e)
                    inPartition(partition = lane, edge = e)
                }
            val partition =
                d.elements
                    .filterIsInstance<UmlActivity>()
                    .single()
                    .partitions
                    .single()
            partition.isDimension shouldBe true
            partition.isExternal shouldBe true
            partition.representsId shouldBe
                d.elements
                    .filterIsInstance<UmlActivityNode>()
                    .first { it.name == "order" }
                    .id
            partition.edgeIds shouldBe
                listOf(
                    d.elements
                        .filterIsInstance<UmlActivityEdge>()
                        .single()
                        .id,
                )
            lane.edgeIds shouldBe emptyList()
        }

        test("inPartition refuses an unknown edge, an unknown partition and more than the cap") {
            shouldThrow<IllegalArgumentException> {
                activityDiagram(name = "d") {
                    lateinit var lane: UmlActivityPartition
                    activity(name = "A") { lane = partition(name = "P") {} }
                    inPartition(partition = lane, edge = UmlActivityEdge(id = "nope", sourceId = "a", targetId = "b"))
                }
            }
            shouldThrow<IllegalArgumentException> {
                activityDiagram(name = "d") {
                    val e = edge(from = action("a"), to = action("b"))
                    inPartition(partition = UmlActivityPartition(id = "nope", name = "nope"), edge = e)
                }
            }
            shouldThrow<IllegalArgumentException> {
                activityDiagram(name = "d") {
                    lateinit var lane: UmlActivityPartition
                    val a = action("a")
                    activity(name = "A") { lane = partition(name = "P") {} }
                    repeat(
                        UmlActivityPartition.MAX_EDGES_PER_PARTITION + 1,
                    ) { inPartition(partition = lane, edge = edge(from = a, to = a)) }
                }
            }
        }
    })
