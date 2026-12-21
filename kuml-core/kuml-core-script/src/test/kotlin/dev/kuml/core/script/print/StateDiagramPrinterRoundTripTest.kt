package dev.kuml.core.script.print

import dev.kuml.core.dsl.stateDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.InProcessScriptEvaluator
import dev.kuml.uml.UmlStateMachine
import dev.kuml.uml.dsl.choice
import dev.kuml.uml.dsl.compositeState
import dev.kuml.uml.dsl.deepHistory
import dev.kuml.uml.dsl.finalState
import dev.kuml.uml.dsl.fork
import dev.kuml.uml.dsl.initialState
import dev.kuml.uml.dsl.join
import dev.kuml.uml.dsl.junction
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import dev.kuml.uml.dsl.shallowHistory
import dev.kuml.uml.dsl.state
import dev.kuml.uml.dsl.transition
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** The compiler-dialect printer writes state diagrams and the script reads back to the same machine. */
class StateDiagramPrinterRoundTripTest :
    StringSpec({
        fun roundTrip(original: KumlDiagram): Pair<String, KumlDiagram> {
            val printed = UmlModelDslPrinter.print(original)
            val result = InProcessScriptEvaluator.evaluate(source = printed, fileName = "state.kuml.kts")
            require(result is EvaluatedScript.Success) { "re-parse failed: $result\n$printed" }
            return printed to (result.diagram as ExtractedDiagram.Uml).diagram
        }

        "the order lifecycle with composite, choice, final states, triggers, guards and effects reads back equal" {
            val original =
                stateDiagram(name = "Order Lifecycle") {
                    val init = initialState()
                    val draft = state(name = "Draft") { entry = "validate()" }
                    val confirmed = state(name = "Confirmed") { entry = "reserveStock()" }
                    val processing =
                        compositeState(name = "Processing") {
                            state(name = "Picking")
                            state(name = "Packing")
                        }
                    val pay = choice(name = "PaymentOK?")
                    val cancelled = finalState(name = "Cancelled")
                    transition(source = init, target = draft)
                    transition(source = draft, target = confirmed) {
                        trigger = "confirm()"
                        guard = "[isValid]"
                    }
                    transition(source = confirmed, target = pay)
                    transition(source = pay, target = processing) { guard = "[paid]" }
                    transition(source = pay, target = cancelled) {
                        guard = "[failed]"
                        effect = "refund(\"all\")"
                    }
                    transition(source = processing.substates[0], target = processing.substates[1]) { trigger = "picked()" }
                }
            val (printed, back) = roundTrip(original)
            printed shouldContain "compositeState(name = \"Processing\""
            (back.elements.single() as UmlStateMachine) shouldBe (original.elements.single() as UmlStateMachine)
        }

        "all pseudostate kinds, state bodies and quoted names read back equal" {
            val original =
                stateDiagram(name = "All \"kinds\" \$x") {
                    initialState(name = "i")
                    val a =
                        state(name = "A\nline") {
                            entry = "e()"
                            exit = "x()"
                            doActivity = "d()"
                            invariant = "v > 0"
                        }
                    val f = fork(name = "f")
                    val j = join(name = "j")
                    val c = junction(name = "c")
                    val h = shallowHistory(name = "h")
                    val dh = deepHistory(name = "dh")
                    transition(source = a, target = f)
                    transition(source = f, target = j)
                    transition(source = j, target = c)
                    transition(source = c, target = h)
                    transition(source = h, target = dh)
                }
            val (_, back) = roundTrip(original)
            (back.elements.single() as UmlStateMachine) shouldBe (original.elements.single() as UmlStateMachine)
        }
    })
