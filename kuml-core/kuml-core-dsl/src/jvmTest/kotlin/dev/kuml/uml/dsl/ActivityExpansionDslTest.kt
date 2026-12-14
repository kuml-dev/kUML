package dev.kuml.uml.dsl

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlExpansionKind
import dev.kuml.uml.UmlPinDirection
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML 2.5.1 16.12: the `expansion { }` builder. */
class ActivityExpansionDslTest :
    FunSpec(body = {
        test("IDs, mode default, children and edge pin IDs") {
            lateinit var region: UmlActivityNode
            lateinit var child: UmlActivityNode
            val d =
                activityDiagram(name = "D") {
                    activity(name = "A") {
                        region = expansion(name = "R", inputs = listOf("in"), outputs = listOf("out")) { child = action("c") }
                    }
                    edge(from = region, to = child, fromPin = "in")
                }
            region.expansionMode shouldBe UmlExpansionKind.ITERATIVE
            region.isStructured shouldBe true
            region.expansionNodes.map { it.id to it.direction } shouldBe
                listOf("${region.id}.in" to UmlPinDirection.IN, "${region.id}.out" to UmlPinDirection.OUT)
            child.parentNodeId shouldBe region.id
            d.elements
                .filterIsInstance<UmlActivityEdge>()
                .single()
                .sourcePinId shouldBe "${region.id}.in"
        }

        test("two blank names give distinct IDs") {
            lateinit var one: UmlActivityNode
            lateinit var two: UmlActivityNode
            activityDiagram(name = "D") {
                activity(name = "A") {
                    one = expansion(inputs = listOf("in")) {}
                    two = expansion(inputs = listOf("in")) {}
                }
            }
            (one.id != two.id) shouldBe true
        }

        test("more than eight nodes and too deep nesting fail") {
            shouldThrow<IllegalArgumentException> {
                activityDiagram(name = "D") {
                    activity(name = "A") { expansion(inputs = (1..9).map { "n$it" }) {} }
                }
            }

            fun ActivityScope.nest(levels: Int) {
                if (levels > 0) expansion(name = "L$levels", inputs = listOf("in")) { nest(levels - 1) }
            }
            shouldThrow<IllegalStateException> {
                activityDiagram(name = "D") {
                    activity(name = "A") { nest(UmlActivityNode.MAX_STRUCTURE_DEPTH + 1) }
                }
            }
        }
    })
