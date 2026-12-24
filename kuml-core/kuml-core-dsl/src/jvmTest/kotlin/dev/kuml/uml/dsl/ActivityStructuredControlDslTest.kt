package dev.kuml.uml.dsl

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlClause
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.constraint.ActivityParameterChecks
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Wave D7: the `conditional { }`, `loop { }` and `sequence { }` builders. */
class ActivityStructuredControlDslTest :
    FunSpec(body = {
        fun structural(d: dev.kuml.core.model.KumlDiagram) =
            ActivityParameterChecks
                .check(d.elements)
                .filter { it.code.startsWith("KUML-UML-E08") || it.code.startsWith("KUML-UML-E09") || it.code.startsWith("KUML-UML-W04") }

        test("a conditional with two clauses: IDs, sections, pins and edge pin IDs") {
            lateinit var cond: UmlActivityNode
            lateinit var first: UmlClause
            lateinit var second: UmlClause
            lateinit var check1: UmlActivityNode
            lateinit var then1: UmlActivityNode
            val d =
                activityDiagram(name = "D") {
                    activity(name = "A") {
                        cond =
                            conditional(name = "route", assured = true) {
                                result(name = "answer", type = "String")
                                first =
                                    clause {
                                        test { check1 = action(name = "isA") { outputPin(name = "ok", type = "Boolean") } }
                                        body { then1 = action(name = "doA") { outputPin(name = "out") } }
                                        decider(check1.pins.single())
                                        bodyOutputs(then1.pins.single())
                                    }
                                second =
                                    clause {
                                        var isB: UmlActivityNode? = null
                                        var doB: UmlActivityNode? = null
                                        test { isB = action(name = "isB") { outputPin(name = "ok", type = "Boolean") } }
                                        body { doB = action(name = "doB") { outputPin(name = "out") } }
                                        decider(isB!!.pins.single())
                                        bodyOutputs(doB!!.pins.single())
                                        after(first)
                                    }
                            }
                    }
                }
            cond.kind shouldBe UmlActivityNodeKind.CONDITIONAL_NODE
            cond.isStructured shouldBe true
            cond.isAssured shouldBe true
            cond.clauses.size shouldBe 2
            first.id shouldBe "${cond.id}#c1"
            second.predecessorClauseIds shouldBe listOf(first.id)
            first.testNodeIds shouldBe listOf(check1.id)
            first.bodyNodeIds shouldBe listOf(then1.id)
            check1.parentNodeId shouldBe cond.id
            cond.pins.single().direction shouldBe UmlPinDirection.OUT
            cond.pins.single().id shouldBe "${cond.id}.answer"
            structural(d) shouldBe emptyList()
        }

        test("a loop: sections, decider, loop variable pins and result") {
            lateinit var lp: UmlActivityNode
            lateinit var test1: UmlActivityNode
            lateinit var body1: UmlActivityNode
            lateinit var setup1: UmlActivityNode
            lateinit var variable: UmlPin
            val d =
                activityDiagram(name = "D") {
                    activity(name = "A") {
                        lp =
                            loop(name = "retry", testedFirst = true) {
                                variable = loopVariable(name = "n", type = "Integer")
                                result(name = "done", type = "Integer")
                                setup { setup1 = action("init") }
                                test { test1 = action(name = "more") { outputPin(name = "ok", type = "Boolean") } }
                                body { body1 = action(name = "step") { outputPin(name = "next", type = "Integer") } }
                                decider(test1.pins.single())
                                bodyOutputs(body1.pins.single())
                            }
                    }
                }
            lp.kind shouldBe UmlActivityNodeKind.LOOP_NODE
            lp.isTestedFirst shouldBe true
            lp.setupNodeIds shouldBe listOf(setup1.id)
            lp.testNodeIds shouldBe listOf(test1.id)
            lp.bodyNodeIds shouldBe listOf(body1.id)
            lp.deciderPinId shouldBe test1.pins.single().id
            variable.id shouldBe "${lp.id}.n"
            lp.loopVariablePinIds shouldBe listOf("${lp.id}.n.var")
            lp.pins.map { it.direction } shouldBe listOf(UmlPinDirection.IN, UmlPinDirection.OUT, UmlPinDirection.OUT)
            structural(d) shouldBe emptyList()
        }

        test("a sequence records the creation order of its direct children only") {
            lateinit var sq: UmlActivityNode
            lateinit var a: UmlActivityNode
            lateinit var b: UmlActivityNode
            lateinit var inner: UmlActivityNode
            lateinit var deep: UmlActivityNode
            val d =
                activityDiagram(name = "D") {
                    activity(name = "A") {
                        sq =
                            sequence(name = "steps") {
                                a = action("one")
                                inner = structured(name = "group") { deep = action("hidden") }
                                b = action("two")
                            }
                    }
                }
            sq.executableNodeIds shouldBe listOf(a.id, inner.id, b.id)
            deep.parentNodeId shouldBe inner.id
            structural(d) shouldBe emptyList()
        }

        test("a conditional inside a loop inside a sequence nests and validates") {
            lateinit var outer: UmlActivityNode
            lateinit var lp: UmlActivityNode
            lateinit var cond: UmlActivityNode
            val d =
                activityDiagram(name = "D") {
                    activity(name = "A") {
                        outer =
                            sequence(name = "outer") {
                                lp =
                                    loop(name = "l") {
                                        loopVariable(name = "v")
                                        result(name = "r")
                                        var t: UmlActivityNode? = null
                                        var b: UmlActivityNode? = null
                                        test { t = action(name = "t") { outputPin(name = "ok", type = "Boolean") } }
                                        body {
                                            b = action(name = "b") { outputPin(name = "o") }
                                            cond =
                                                conditional(name = "c", assured = true) {
                                                    clause {
                                                        var ct: UmlActivityNode? = null
                                                        test { ct = action(name = "ct") { outputPin(name = "ok", type = "Boolean") } }
                                                        body { action("cb") }
                                                        decider(ct!!.pins.single())
                                                    }
                                                }
                                        }
                                        decider(t!!.pins.single())
                                        bodyOutputs(b!!.pins.single())
                                    }
                            }
                    }
                }
            outer.executableNodeIds shouldBe listOf(lp.id)
            cond.parentNodeId shouldBe lp.id
            lp.bodyNodeIds.contains(cond.id) shouldBe true
            cond.clauses
                .single()
                .testNodeIds.size shouldBe 1
            structural(d) shouldBe emptyList()
        }

        test("limits throw IllegalArgumentException; too deep nesting throws IllegalStateException") {
            shouldThrow<IllegalArgumentException> {
                activityDiagram(name = "D") {
                    activity(name = "A") {
                        conditional {
                            repeat(UmlClause.MAX_PER_NODE + 1) { clause {} }
                        }
                    }
                }
            }
            shouldThrow<IllegalArgumentException> {
                activityDiagram(name = "D") {
                    activity(name = "A") {
                        sequence { repeat(UmlClause.MAX_SECTION_NODES + 1) { action("n$it") } }
                    }
                }
            }

            fun ActivityScope.nest(levels: Int) {
                if (levels > 0) sequence(name = "L$levels") { nest(levels - 1) }
            }
            shouldThrow<IllegalStateException> {
                activityDiagram(name = "D") {
                    activity(name = "A") { nest(UmlActivityNode.MAX_STRUCTURE_DEPTH + 1) }
                }
            }
        }
    })
