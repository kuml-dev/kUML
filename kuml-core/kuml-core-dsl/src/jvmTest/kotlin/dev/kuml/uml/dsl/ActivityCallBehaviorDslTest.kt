package dev.kuml.uml.dsl

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.constraint.ActivityParameterChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

/** UML-0083: `callBehavior(...)` in the activity diagram builder and in an activity scope. */
class ActivityCallBehaviorDslTest :
    FunSpec({
        test("the handle and the ID overload build the same node") {
            val d =
                activityDiagram(name = "Calls") {
                    val callee = activity(name = "Callee") { }
                    callBehavior(name = "byHandle", calls = callee)
                    callBehavior(name = "byId", calls = callee.id)
                }
            val callee = d.elements.filterIsInstance<UmlActivity>().single()
            val nodes = d.elements.filterIsInstance<UmlActivityNode>()
            nodes.map { it.kind }.distinct() shouldBe listOf(UmlActivityNodeKind.CALL_BEHAVIOR)
            nodes.map { it.calledActivityId } shouldBe listOf(callee.id, callee.id)
            nodes.map { it.name } shouldBe listOf("byHandle", "byId")
            ActivityParameterChecks.check(d.elements).shouldBeEmpty()
        }

        test("inside an activity scope the node belongs to that frame, and an activity may call itself") {
            lateinit var call: UmlActivityNode
            val d =
                activityDiagram(name = "Rec") {
                    activity(name = "Loop") { call = callBehavior(calls = "Loop") }
                }
            val loop = d.elements.filterIsInstance<UmlActivity>().single()
            loop.id shouldBe "Loop"
            call.ownerActivityId shouldBe loop.id
            call.calledActivityId shouldBe loop.id
            call.name shouldBe ""
            ActivityParameterChecks.check(d.elements).shouldBeEmpty()
        }

        test("a blank name still gets a stable, distinct ID; an unknown target is a validation error") {
            val d =
                activityDiagram(name = "X") {
                    callBehavior(calls = "nope")
                    callBehavior(calls = "nope")
                }
            val ids = d.elements.filterIsInstance<UmlActivityNode>().map { it.id }
            ids.toSet().size shouldBe 2
            ActivityParameterChecks.check(d.elements).map { it.code } shouldBe listOf("KUML-UML-E050", "KUML-UML-E050")
        }

        test("other nodes keep no called activity (JSON stays as before)") {
            val d = activityDiagram(name = "Y") { action(name = "A") }
            d.elements
                .filterIsInstance<UmlActivityNode>()
                .single()
                .calledActivityId shouldBe null
        }
    })
