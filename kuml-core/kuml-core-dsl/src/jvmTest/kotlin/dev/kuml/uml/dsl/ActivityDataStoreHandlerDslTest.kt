package dev.kuml.uml.dsl

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlExceptionHandler
import dev.kuml.uml.constraint.ActivityParameterChecks
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

/** Wave D1: `dataStore` and `exceptionHandler` on the diagram builder and in an activity scope. */
class ActivityDataStoreHandlerDslTest :
    FunSpec({
        test("dataStore creates a DATA_STORE node without pins") {
            val d = activityDiagram(name = "S") { dataStore("Orders") }
            val n = d.elements.filterIsInstance<UmlActivityNode>().single()
            n.kind shouldBe UmlActivityNodeKind.DATA_STORE
            n.pins.shouldBeEmpty()
        }

        test("an activity scope handler uses the single input pin of the body and stores itself in the activity") {
            lateinit var h: UmlExceptionHandler
            val d =
                activityDiagram(name = "H") {
                    activity(name = "A") {
                        val pay = action("Pay")
                        val fail = action(name = "Handle failure") { inputPin(name = "error", type = "PaymentError") }
                        h = exceptionHandler(protectedNode = pay, handlerBody = fail, exceptionTypes = listOf("PaymentError"))
                    }
                }
            val activity = d.elements.filterIsInstance<UmlActivity>().single()
            activity.exceptionHandlers shouldBe listOf(h)
            h.exceptionInputPinId.endsWith(".error") shouldBe true
            h.id.startsWith("handler:") shouldBe true
            ActivityParameterChecks.check(d.elements).filter { it.code.endsWith("E066") }.shouldBeEmpty()
        }

        test("the diagram builder form finds the owning activity; an explicit exceptionInput is honoured") {
            lateinit var pay: UmlActivityNode
            lateinit var fail: UmlActivityNode
            val d =
                activityDiagram(name = "H") {
                    activity(name = "A") {
                        pay = action("Pay")
                        fail =
                            action(name = "Handle failure") {
                                inputPin(name = "error")
                                inputPin(name = "context")
                            }
                    }
                    exceptionHandler(protectedNode = pay, handlerBody = fail, exceptionTypes = listOf("E1", "E2"), exceptionInput = "error")
                }
            val h =
                d.elements
                    .filterIsInstance<UmlActivity>()
                    .single()
                    .exceptionHandlers
                    .single()
            h.exceptionInputPinId shouldBe "${fail.id}.error"
            h.exceptionTypes shouldBe listOf("E1", "E2")
        }

        test("without exceptionInput and with several input pins validation reports E066") {
            val d =
                activityDiagram(name = "H") {
                    activity(name = "A") {
                        val pay = action("Pay")
                        val fail =
                            action(name = "Handle") {
                                inputPin(name = "a")
                                inputPin(name = "b")
                            }
                        exceptionHandler(protectedNode = pay, handlerBody = fail, exceptionTypes = listOf("E"))
                    }
                }
            ActivityParameterChecks.check(d.elements).any { it.code.endsWith("E066") } shouldBe true
        }

        test("handler IDs are unique for the same pair") {
            val d =
                activityDiagram(name = "H") {
                    activity(name = "A") {
                        val pay = action("Pay")
                        val fail = action(name = "Handle") { inputPin(name = "e") }
                        exceptionHandler(protectedNode = pay, handlerBody = fail, exceptionTypes = listOf("A"))
                        exceptionHandler(protectedNode = pay, handlerBody = fail, exceptionTypes = listOf("B"))
                    }
                }
            d.elements
                .filterIsInstance<UmlActivity>()
                .single()
                .exceptionHandlers
                .map { it.id }
                .toSet()
                .size shouldBe 2
        }

        test("invalid type lists are refused") {
            activityDiagram(name = "H") {
                activity(name = "A") {
                    val pay = action("Pay")
                    val fail = action(name = "Handle") { inputPin(name = "e") }
                    shouldThrow<IllegalArgumentException> {
                        exceptionHandler(
                            protectedNode = pay,
                            handlerBody = fail,
                            exceptionTypes = emptyList(),
                        )
                    }
                    shouldThrow<IllegalArgumentException> {
                        exceptionHandler(
                            protectedNode = pay,
                            handlerBody = fail,
                            exceptionTypes = listOf(" "),
                        )
                    }
                    shouldThrow<IllegalArgumentException> {
                        exceptionHandler(protectedNode = pay, handlerBody = fail, exceptionTypes = listOf("x".repeat(129)))
                    }
                    shouldThrow<IllegalArgumentException> {
                        exceptionHandler(
                            protectedNode = pay,
                            handlerBody = fail,
                            exceptionTypes = (1..9).map { "T$it" },
                        )
                    }
                }
            }
        }

        test("the diagram builder form without an activity frame fails") {
            shouldThrow<IllegalStateException> {
                activityDiagram(name = "H") {
                    val a = action("Pay")
                    val b = action(name = "Handle") { inputPin(name = "e") }
                    exceptionHandler(protectedNode = a, handlerBody = b, exceptionTypes = listOf("E"))
                }
            }
        }
    })
