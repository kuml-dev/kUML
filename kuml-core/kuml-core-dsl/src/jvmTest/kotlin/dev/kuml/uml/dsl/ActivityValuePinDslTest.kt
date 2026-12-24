package dev.kuml.uml.dsl

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinExpressions
import dev.kuml.uml.constraint.ActivityParameterChecks
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** Wave D8: the `valuePin` and `actionInputPin` builders. */
class ActivityValuePinDslTest :
    FunSpec(body = {
        fun findings(d: dev.kuml.core.model.KumlDiagram) =
            ActivityParameterChecks
                .check(d.elements)
                .filter {
                    it.code.startsWith("KUML-UML-E09") ||
                        it.code.startsWith("KUML-UML-E10") ||
                        it.code == "KUML-UML-W046" ||
                        it.code == "KUML-UML-W048"
                }

        test("a value pin keeps name, value and type; the pin ID follows the action ID") {
            lateinit var a: UmlActivityNode
            val d =
                activityDiagram(name = "D") {
                    activity(name = "A") {
                        a = action(name = "Apply") { valuePin(name = "rate", value = "0.1", type = "Real") }
                    }
                }
            val p = a.pins.single()
            p.id shouldBe "${a.id}.rate"
            p.valueText shouldBe "0.1"
            p.type shouldBe "Real"
            p.isValuePin shouldBe true
            findings(d).shouldBeEmpty()
        }

        test("an action input pin creates one owned node that is a plain node of the activity") {
            lateinit var a: UmlActivityNode
            lateinit var readNode: UmlActivityNode
            val d =
                activityDiagram(name = "D") {
                    activity(name = "A") {
                        val v = variable(name = "subtotal", type = "Money")
                        a =
                            action(name = "Apply") {
                                actionInputPin(name = "base", type = "Money") {
                                    readVariable(variable = v).also {
                                        readNode =
                                            it
                                    }
                                }
                            }
                    }
                }
            val p = a.pins.single()
            p.fromActionId shouldBe readNode.id
            p.isActionInputPin shouldBe true
            readNode.parentNodeId shouldBe null
            readNode.ownerActivityId shouldBe a.ownerActivityId
            UmlPinExpressions.embeddedActionIds(d.elements.filterIsInstance<UmlActivityNode>()) shouldBe setOf(readNode.id)
            findings(d).shouldBeEmpty()
        }

        test("a two-level chain: Add(subtotal, shipping)") {
            lateinit var a: UmlActivityNode
            val d =
                activityDiagram(name = "D") {
                    activity(name = "A") {
                        val s = variable(name = "subtotal", type = "Money")
                        val sh = variable(name = "shipping", type = "Money")
                        a =
                            action(name = "Apply") {
                                actionInputPin(name = "total", type = "Money") {
                                    action(name = "Add") {
                                        actionInputPin(name = "a", type = "Money") { readVariable(variable = s) }
                                        actionInputPin(name = "b", type = "Money") { readVariable(variable = sh) }
                                        outputPin(name = "sum", type = "Money")
                                    }
                                }
                            }
                    }
                }
            val nodes = d.elements.filterIsInstance<UmlActivityNode>()
            nodes.size shouldBe 4
            val view =
                UmlPinExpressions
                    .resolve(
                        nodes = nodes,
                        activitiesById =
                            d.elements.filterIsInstance<dev.kuml.uml.UmlActivity>().associateBy {
                                it.id
                            },
                    )
            view
                .first { it.id == a.id }
                .pins
                .single()
                .displayLabel() shouldBe "total : Money = Add(subtotal, shipping)"
            findings(d).shouldBeEmpty()
        }

        test("an owned node inside a structured node belongs to no section and has no parent") {
            lateinit var seq: UmlActivityNode
            val d =
                activityDiagram(name = "D") {
                    activity(name = "A") {
                        val s = variable(name = "x", type = "T")
                        seq =
                            sequence(name = "S") {
                                action(name = "Use") { actionInputPin(name = "in", type = "T") { readVariable(variable = s) } }
                            }
                    }
                }
            val owned = d.elements.filterIsInstance<UmlActivityNode>().single { it.kind == dev.kuml.uml.UmlActivityNodeKind.READ_VARIABLE }
            owned.parentNodeId shouldBe null
            val fresh = d.elements.filterIsInstance<UmlActivityNode>().single { it.id == seq.id }
            (owned.id in fresh.executableNodeIds) shouldBe false
            fresh.executableNodeIds.size shouldBe 1
            findings(d).shouldBeEmpty()
            ActivityParameterChecks.check(d.elements).filter { it.code.startsWith("KUML-UML-E08") }.shouldBeEmpty()
        }

        test("the from block must create exactly one node") {
            shouldThrow<IllegalArgumentException> {
                activityDiagram(name = "D") {
                    activity(name = "A") {
                        action(name = "x") {
                            actionInputPin(name = "p") {
                                action("one")
                                action("two")
                            }
                        }
                    }
                }
            }.message shouldContain "exactly one"
            // an initial node is one node, so the builder takes it; validation refuses it as a fromAction (E097)
            val bad =
                activityDiagram(name = "D") {
                    activity(name = "A") { action(name = "x") { actionInputPin(name = "p") { initial() } } }
                }
            ActivityParameterChecks.check(bad.elements).any { it.code == "KUML-UML-E097" } shouldBe true
            shouldThrow<IllegalArgumentException> {
                activityDiagram(name = "D") {
                    activity(name = "A") {
                        val other = action("other")
                        action(name = "x") {
                            actionInputPin(name = "p") {
                                action("inner")
                                other
                            }
                        }
                    }
                }
            }
        }

        test("a chain of eight levels is accepted, nine are refused") {
            fun build(levels: Int) =
                activityDiagram(name = "D") {
                    activity(name = "A") {
                        fun nest(level: Int): UmlActivityNode =
                            action(name = "n$level") {
                                if (level < levels) actionInputPin(name = "p") { nest(level + 1) }
                                outputPin(name = "o")
                            }
                        nest(0)
                    }
                }
            findings(build(8)).shouldBeEmpty()
            shouldThrow<IllegalStateException> { build(9) }.message shouldContain "nested too deeply"
        }

        test("a value longer than 200 characters is refused early") {
            shouldThrow<IllegalArgumentException> {
                activityDiagram(name = "D") {
                    activity(
                        name = "A",
                    ) { action(name = "x") { valuePin(name = "v", value = "x".repeat(UmlActivityNode.MAX_EVENT_TEXT_CHARS + 1)) } }
                }
            }
            activityDiagram(name = "D") {
                activity(
                    name = "A",
                ) { action(name = "x") { valuePin(name = "v", value = "x".repeat(UmlActivityNode.MAX_EVENT_TEXT_CHARS)) } }
            }
        }

        test("an action input pin outside an activity block says so") {
            shouldThrow<IllegalStateException> {
                activityDiagram(name = "D") { action(name = "x") { actionInputPin(name = "p") { error("never") } } }
            }.message shouldContain "activity"
        }

        test("two owned nodes of equal name get distinct IDs") {
            lateinit var a: UmlActivityNode
            activityDiagram(name = "D") {
                activity(name = "A") {
                    val v = variable(name = "x")
                    a =
                        action(name = "two") {
                            actionInputPin(name = "a") { readVariable(variable = v) }
                            actionInputPin(name = "b") { readVariable(variable = v) }
                        }
                }
            }
            a.pins
                .map { it.fromActionId }
                .toSet()
                .size shouldBe 2
            (a.pins.all { it is UmlPin }) shouldBe true
        }
    })
