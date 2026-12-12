package dev.kuml.uml.dsl

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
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

        test("nested partition throws, and the scope stays usable") {
            shouldThrow<IllegalStateException> {
                activityDiagram(name = "X") {
                    activity(name = "A") { partition(name = "P") { partition(name = "Q") { action("x") } } }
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
    })
