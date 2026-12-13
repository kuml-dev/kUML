package dev.kuml.uml.dsl

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlInterruptibleRegion
import dev.kuml.uml.constraint.ActivityParameterChecks
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

/** UML-0090: `region(...)`, `structured(...)` in an activity scope and `interrupts(...)` on the diagram. */
class ActivityRegionDslTest :
    FunSpec({
        test("region sets the membership and the regions of the activity") {
            lateinit var a: UmlActivityNode
            lateinit var b: UmlActivityNode
            lateinit var c: UmlActivityNode
            val d =
                activityDiagram(name = "Regions") {
                    activity(name = "Order") {
                        region(name = "Pay") {
                            a = action("charge")
                            b = action("confirm")
                        }
                        c = action("outside")
                    }
                }
            val act = d.elements.filterIsInstance<UmlActivity>().single()
            act.regions.map { it.id } shouldBe listOf("Order.region.Pay")
            a.regionIds shouldBe listOf("Order.region.Pay")
            b.regionIds shouldBe listOf("Order.region.Pay")
            c.regionIds shouldBe emptyList()
        }

        test("nested regions: the node belongs to both") {
            lateinit var n: UmlActivityNode
            val d =
                activityDiagram(name = "Regions") {
                    activity(name = "A") { region(name = "Outer") { region(name = "Inner") { n = action("x") } } }
                }
            n.regionIds shouldBe listOf("A.region.Outer", "A.region.Inner")
            d.elements
                .filterIsInstance<UmlActivity>()
                .single()
                .regions.size shouldBe 2
        }

        test("structured collects children, nests, and children get the owner activity") {
            lateinit var s: UmlActivityNode
            lateinit var inner: UmlActivityNode
            lateinit var c1: UmlActivityNode
            lateinit var c2: UmlActivityNode
            activityDiagram(name = "S") {
                activity(name = "A") {
                    s =
                        structured(name = "outer") {
                            c1 = action("c1")
                            inner = structured(name = "inner") { c2 = action("c2") }
                        }
                }
            }
            s.isStructured shouldBe true
            s.parentNodeId shouldBe null
            c1.parentNodeId shouldBe s.id
            inner.parentNodeId shouldBe s.id
            c2.parentNodeId shouldBe inner.id
            c2.ownerActivityId shouldBe "A"
        }

        test("structured inside partition and region inherits both") {
            lateinit var s: UmlActivityNode
            lateinit var c: UmlActivityNode
            activityDiagram(name = "S") {
                activity(name = "A") {
                    partition(name = "P") {
                        region(name = "R") { s = structured(name = "s") { c = action("c") } }
                    }
                }
            }
            s.partitionIds shouldBe listOf("A.P")
            s.regionIds shouldBe listOf("A.region.R")
            c.partitionIds shouldBe listOf("A.P")
            c.regionIds shouldBe listOf("A.region.R")
        }

        test("interrupts sets interruptingEdgeIds and is idempotent") {
            lateinit var r: UmlInterruptibleRegion
            val d =
                activityDiagram(name = "I") {
                    lateinit var inside: UmlActivityNode
                    lateinit var outside: UmlActivityNode
                    activity(name = "A") {
                        r = region(name = "R") { inside = action("in") }
                        outside = action("out")
                    }
                    val e = edge(from = inside, to = outside)
                    interrupts(region = r, edge = e)
                    interrupts(region = r, edge = e)
                }
            val act = d.elements.filterIsInstance<UmlActivity>().single()
            act.regions
                .single()
                .interruptingEdgeIds.size shouldBe 1
            ActivityParameterChecks.check(d.elements).shouldBeEmpty()
        }

        test("interrupts with an unknown region throws") {
            shouldThrow<IllegalArgumentException> {
                activityDiagram(name = "I") {
                    lateinit var a: UmlActivityNode
                    lateinit var b: UmlActivityNode
                    activity(name = "A") {
                        a = action("a")
                        b = action("b")
                    }
                    interrupts(region = UmlInterruptibleRegion(id = "nope", name = "nope"), edge = edge(from = a, to = b))
                }
            }
        }

        test("depth and count caps throw") {
            shouldThrow<IllegalStateException> {
                activityDiagram(name = "X") {
                    activity(name = "A") {
                        fun nest(level: Int) {
                            if (level <= UmlActivityNode.MAX_STRUCTURE_DEPTH + 1) structured(name = "s$level") { nest(level + 1) }
                        }
                        nest(0)
                    }
                }
            }
            shouldThrow<IllegalStateException> {
                activityDiagram(name = "X") {
                    activity(name = "A") { repeat(UmlActivity.MAX_REGIONS + 1) { region(name = "r$it") { action("x$it") } } }
                }
            }
        }

        test("equal region names get distinct IDs") {
            val d =
                activityDiagram(name = "X") {
                    activity(name = "A") {
                        region(name = "R") { action("x") }
                        region(name = "R") { action("y") }
                    }
                }
            d.elements
                .filterIsInstance<UmlActivity>()
                .single()
                .regions
                .map { it.id }
                .toSet()
                .size shouldBe 2
            ActivityParameterChecks.check(d.elements).shouldBeEmpty()
        }
    })
